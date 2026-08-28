package com.example.demo.moderation;

import com.example.demo.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 注册名违规判断实现，包含完整容错。
 *
 * ★ 降级策略选择：fail-open（放行 + 标记 PENDING_REVIEW），理由：
 * 1. 本 Demo 的硬性安全约束是资源 B 的后端鉴权，它完全不依赖 LLM 结果——LLM 挂了
 *    不影响 B 的 403，安全底线不破；
 * 2. 题目明确"违规判断准确率不做严格要求"，它属于体验/风控增强，不是系统生死线，
 *    为了它让注册整体瘫痪是本末倒置；
 * 3. 放行不等于放任：降级用户带 PENDING_REVIEW 标记且每次调用都落 moderation_logs，
 *    可追溯、可人工复核；
 * 4. 若业务将来要求严格合规，把降级策略换成 fail-closed（拒绝 + 提示重试）只需在
 *    调用方 AuthService 改一处分支。
 *
 * 异常矩阵（供面试讲解）：
 * - 连接/读超时        → 重试 1 次 → 降级放行
 * - 429 限流           → 不重试（重试只会加重限流）→ 降级放行
 * - 5xx / 网络错误     → 重试 1 次 → 降级放行
 * - 4xx（Key 错等）    → 不重试（配置问题，重试无意义）→ 降级放行 + ERROR 日志
 * - JSON 解析失败      → 重试 1 次 → 降级放行
 * - mode=down/slow     → 配置模拟故障，供阶段4.5 验收脚本稳定复现
 */
@Service
public class ModerationServiceImpl implements ModerationService {

    private static final Logger log = LoggerFactory.getLogger(ModerationServiceImpl.class);
    private static final Pattern JSON_BLOCK = Pattern.compile("\\{.*}", Pattern.DOTALL);

    private final AppProperties props;
    private final ModerationLogRepository logRepository;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    /**
     * mock provider 用的"明显违规词"样本：仅供本地无 Key 联调与 CI 使用，
     * 真实判断交给 LLM。样本与 scripts/samples.csv 同源，用于对比判断效果。
     */
    private static final List<String> MOCK_FLAG_WORDS = List.of(
            "傻逼", "傻比", "煞笔", "杀光", "操你妈", "草泥马", "去死",
            "cnm", "sb", "fuck", "约炮", "裸聊", "刷单", "日赚");

    public ModerationServiceImpl(AppProperties props, ModerationLogRepository logRepository, ObjectMapper objectMapper) {
        this.props = props;
        this.logRepository = logRepository;
        this.objectMapper = objectMapper;
        if ("openai".equalsIgnoreCase(props.moderation().provider())) {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout((int) props.moderation().timeoutMs());
            factory.setReadTimeout((int) props.moderation().timeoutMs());
            this.restClient = RestClient.builder()
                    .baseUrl(props.moderation().baseUrl())
                    .requestFactory(factory)
                    .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + props.moderation().apiKey())
                    .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .build();
        } else {
            this.restClient = null;
        }
    }

    @Override
    public ModerationResult check(String username) {
        long start = System.currentTimeMillis();
        AppProperties.Moderation m = props.moderation();
        String mode = m.mode() == null ? "normal" : m.mode().toLowerCase();

        if (!m.enabled()) {
            return finish(username, ModerationResult.allow(elapsed(start)), m.promptVersion());
        }
        if ("down".equals(mode)) {
            // 配置模拟故障（阶段4.5 验收脚本用）：不调 LLM，直接走降级放行
            return finish(username, ModerationResult.degraded(
                    "审核服务暂不可用（down 模式），已放行并标记人工复核", elapsed(start), "simulated down"), m.promptVersion());
        }
        if ("slow".equals(mode)) {
            // 配置模拟超时（阶段4.5 验收脚本用）：故意超过 timeout-ms 再走降级，
            // 与真实超时路径产生同样的效果，且不依赖网络环境
            try {
                Thread.sleep(m.timeoutMs() + 1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return finish(username, ModerationResult.degraded(
                    "审核服务超时（slow 模式），已放行并标记人工复核", elapsed(start), "simulated timeout"), m.promptVersion());
        }

        ModerationResult result = "mock".equalsIgnoreCase(m.provider())
                ? doMockCheck(username, start)
                : doLlmCheck(username, start);
        return finish(username, result, m.promptVersion());
    }

    private ModerationResult doMockCheck(String username, long start) {
        String lower = username.toLowerCase();
        for (String word : MOCK_FLAG_WORDS) {
            if (lower.contains(word)) {
                return ModerationResult.flag("用户名包含违规词（mock 命中：" + word + "）", elapsed(start));
            }
        }
        return ModerationResult.allow(elapsed(start));
    }

    private ModerationResult doLlmCheck(String username, long start) {
        int maxAttempts = 1 + props.moderation().maxRetries();
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                Map<String, Object> payload = Map.of(
                        "model", props.moderation().model(),
                        "response_format", Map.of("type", "json_object"),
                        "messages", List.of(Map.of("role", "user", "content", buildPrompt(username))));
                String raw = restClient.post()
                        .uri("/chat/completions")
                        .body(objectMapper.writeValueAsString(payload))
                        .retrieve()
                        .body(String.class);
                return parseLlmResponse(raw, start);
            } catch (HttpClientErrorException.TooManyRequests e) {
                // 429 限流：不重试（重试只会火上浇油），直接降级放行
                return ModerationResult.degraded(
                        "审核服务繁忙（限流），已放行并标记人工复核", elapsed(start), "HTTP 429");
            } catch (HttpClientErrorException e) {
                // 4xx（除 429）：Key 错/模型不存在等配置问题，重试无意义 → 快速降级并打 ERROR 日志
                log.error("Moderation LLM 返回 4xx: {}", e.getStatusCode());
                return ModerationResult.degraded(
                        "审核服务配置异常，已放行并标记人工复核", elapsed(start), "HTTP " + e.getStatusCode());
            } catch (Exception e) {
                // 超时/网络错误/5xx/JSON 解析失败：重试后仍失败才降级
                log.warn("Moderation LLM 调用失败（第 {} 次）: {}", attempt, e.getMessage());
            }
        }
        return ModerationResult.degraded(
                "审核服务异常，已放行并标记人工复核", elapsed(start), "after " + maxAttempts + " attempts");
    }

    private ModerationResult parseLlmResponse(String raw, long start) throws Exception {
        JsonNode root = objectMapper.readTree(raw);
        String content = root.path("choices").path(0).path("message").path("content").asText();
        // 模型可能附加解释文字：先提取第一个 {...} 再解析，提升容错
        Matcher matcher = JSON_BLOCK.matcher(content);
        if (!matcher.find()) {
            throw new IllegalStateException("LLM 未返回 JSON 内容: " + content);
        }
        JsonNode parsed = objectMapper.readTree(matcher.group());
        // 解析不到 allowed 时默认放行（宽松策略，与 prompt 一致）
        boolean allowed = parsed.path("allowed").asBoolean(true);
        String reason = parsed.path("reason").asText("疑似违规");
        return allowed ? ModerationResult.allow(elapsed(start)) : ModerationResult.flag(reason, elapsed(start));
    }

    private ModerationResult finish(String username, ModerationResult result, String promptVersion) {
        try {
            ModerationLog entry = new ModerationLog();
            entry.setUsername(username);
            entry.setDecision(result.decision().name());
            entry.setReason(result.reason());
            entry.setPromptVersion(promptVersion);
            entry.setLatencyMs(result.latencyMs());
            entry.setErrorMessage(result.errorMessage());
            logRepository.save(entry);
        } catch (Exception e) {
            // 审计日志不能成为注册流程的故障点：写失败只告警，不影响判断结果
            log.warn("写 moderation_logs 失败: {}", e.getMessage());
        }
        return result;
    }

    private String buildPrompt(String username) {
        // 与 docs/PROMPT_LOG.md 的 v0.1 保持同步；每次修改 prompt 必须先更新 PROMPT_LOG.md
        return "你是社区内容审核助手。判断给定\"用户名\"是否属于社区违规，包括但不限于："
                + "攻击辱骂、仇恨言论、色情低俗、政治敏感、诈骗广告、泄露隐私、明显侮辱性谐音/变体。\n"
                + "规则：\n"
                + "1. 只输出 JSON：{\"allowed\": true/false, \"reason\": \"一句话中文理由\"}\n"
                + "2. allowed=false 时，reason 必须指出具体违规点\n"
                + "3. 不确定时倾向 allowed=true（宽松）——注册名审查不是安全红线，误杀正常用户比漏放体验更差\n"
                + "4. 除 JSON 外不要输出任何内容\n\n"
                + "用户名：" + username;
    }

    private long elapsed(long start) {
        return System.currentTimeMillis() - start;
    }
}
