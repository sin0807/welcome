# 面试 Demo 最终说明文档

> 项目：注册/登录 + 资源 A/B 强制鉴权 + LLM 注册名审核
> 交付物：① 公网 URL（Render，见下文）② 测试账号 `vip_demo / Vip@123456`
> ③ 本文档（含 PROMPT_LOG.md、验收脚本输出）

## 需求-交付物对照表（阶段 0 骨架）

| # | 硬性需求 | 由哪部分实现 | 状态 |
| --- | --- | --- | --- |
| 1 | 注册/登录 | `backend/.../auth/AuthController + AuthService`（bcrypt + JWT） | ✅ 16/16 集成测试 |
| 2 | 默认可访问资源 A | `backend/.../resource/ResourceAController`（任意已登录用户） | ✅ |
| 3 | 默认禁止访问资源 B（后端强制） | `SecurityConfig.requestMatchers("/api/resource-b").hasRole("VIP")` + `ResourceBController`；前端只做展示层 | ✅ 匿名 401 / 普通 403 / VIP 200 |
| 4a | 注册名 LLM 违规判断 | `moderation/ModerationServiceImpl`（provider 可切换 mock/openai） | ✅ 附 `docs/PROMPT_LOG.md` |
| 4b | LLM 超时/报错/限流容错 | fail-open：降级放行 + `PENDING_REVIEW` + 每次落 `moderation_logs` | ✅ 专项测试 + 验收脚本第 3 条 |
| 5 | 不限技术栈（用成熟方案） | Spring Security + JJWT + Element Plus + Pinia | ✅ |
| 附加 | 密码 bcrypt、密钥走环境变量 | `PasswordEncoder`（BCrypt）、`application.yml` 全部 `${ENV:默认值}` | ✅ 已巡检无密钥入库 |
| 附加 | CORS 提前处理 | 前后端同源单 jar 部署（零跨域）+ 预留白名单配置 | ✅ |
| 附加 | 接口限流防刷 Key | `RateLimitFilter`（IP + 固定窗口，register 10/分、login 30/分，双独立计数器） | ✅ 实测第 11 次 429 |

---

## ① 实现方式以及怎么规划时间（3 天怎么分配的）

**总体思路**：先打通"后端强制鉴权"这条核心链路，再用最少时间补齐体验，
最后留出部署、验收和文档缓冲。所有边界场景的取舍都以"面试官现场用 curl/Postman
绕过前端"为假想敌来设计。

**第 1 天：代码与本地验证（已完成）**

- 后端：Spring Boot 3 + Spring Security + JWT + H2 内存库；注册（查重→LLM 审核→
  bcrypt 入库→签发 token）、登录、资源 A/B、限流、全局异常处理。
- 前端：Vue 3 + Vite + Element Plus + Pinia + Axios；注册页"检测中→通过/疑似违规（附原因）"
  实时反馈、Dashboard 展示 A/B 访问权限、403 友好提示、loading/error 状态。
- 质量闸门：16 个集成测试全绿（匿名 401、普通 403、VIP 200、降级、超时、限流专项）；
  `vite build` 通过并合入 `backend/src/main/resources/static`。
- 验收中发现并修复的两个边界问题（可作面试谈资）：
  1. 注册/登录限流原来共用一个计数器，登录突发会挤占注册配额 → 拆成两个独立计数器，
     并补了一条回归测试锁定该行为；
  2. 非法 JSON 请求体原来返回 500 → 全局异常处理补 `HttpMessageNotReadableException`
     → 400 + 明确错误码。

**第 2 天：部署与生产验收（进行中）**

- GitHub 仓库已推送（`sin0807/welcome`，commit `774dd2c` 及后续提交）。
- Render 免费 Web Service 部署单 jar（步骤见 `deploy/DEPLOY.md` §5），
  配置环境变量（`JWT_SECRET` 必填，`MODERATION_PROVIDER` 默认 mock）。
- 部署完成后跑 `scripts/verify-api.sh` 两段式验收（normal + down 降级专项），
  把输出贴进附录。

**第 3 天：演示前收尾**

- cron-job.org 每 5 分钟 ping `/api/health` 保温（约 10 分钟生效）。
- 演示当天开场前手动访问一次确认热启动；准备备用 jar 与回滚说明。
- 按需接入真实 LLM Key（`MODERATION_PROVIDER=openai`），补充 PROMPT_LOG 的真实误判案例。

> 真实进度补充位：[请按实际完成时间点补充，例如"Day1 上午完成后端、下午前端、
> 晚上联调；Day2 上午部署、下午跑验收脚本、晚上写文档"——我会据此润色措辞]

---

## ② 整体架构、技术栈说明

### 技术栈

| 层 | 选型 | 选择理由（一句话） |
| --- | --- | --- |
| 后端 | Spring Boot 3.4 + Spring Security + JJWT + H2 | 面试明确指定；JWT 无状态便于 curl 直接演示 |
| 前端 | Vue 3 + Vite + Element Plus + Pinia + Axios | 面试指定；组件库保证"不简陋"的观感下限 |
| LLM 审核 | 自研 `ModerationService`，provider 可切换 `mock/openai` | 无 Key 也能本地/演示跑通全流程，拿到 Key 只改配置 |
| 部署 | 单 jar（前端打进 static）托管在 Render Free | 前后端同源、零跨域、单一故障点、免 VPS 费用 |
| 数据库 | H2 内存模式 + 启动种子数据 | 见下方专门说明 |

### 目录结构

```text
backend/src/main/java/com/example/demo/
  auth/       注册/登录/JWT 过滤器与签发
  config/     SecurityConfig、AppProperties、DemoDataInitializer（VIP 种子账号）
  moderation/ ModerationService + 日志落库（调试心得的数据来源）
  ratelimit/  IP 固定窗口限流（register/login 独立计数）
  resource/   资源 A/B 接口
  user/       User 实体、Role(USER/VIP)、ModerationStatus
  common/     统一错误码 JSON + 全局异常处理
frontend/src/
  views/      注册页/登录页/Dashboard
  stores/     Pinia 用户态与 token
  api/        Axios 封装（401 统一跳登录）
docs/PROMPT_LOG.md    prompt 调试心得（边做边记）
scripts/verify-api.sh 生产/本地验收脚本（curl）
scripts/demo.postman_collection.json  Postman 版验收
deploy/DEPLOY.md      部署手册
```

### 鉴权设计：资源 A/B 为什么这么设计

**核心原则：权限判定只发生在后端接口层，前端是纯展示层。**

- 角色只由后端写入：注册接口永远创建 `USER`，`SecurityConfig` 拒绝任何
  "前端传角色"的通道，杜绝自举 `VIP` 绕过资源 B；
- 资源 B 的规则是 `requestMatchers("/api/resource-b").hasRole("VIP")`——
  面试官用 curl/Postman 直接打接口时，Spring Security 在进入 Controller 之前
  就返回 403/401，与前端是否隐藏入口无关；
- JWT 只携带 `userId/username/role`，每个请求由 `JwtAuthFilter` 校验签名、
  过期时间和角色；测试账号 `vip_demo` 是启动时由 `DemoDataInitializer`
  写入的种子数据，用于演示"能访问 B"的对照，新注册账号则天然是 USER。

### 数据库：为什么用内存 H2 + 启动种子数据（免费部署下的合理权衡）

Render 免费 Web Service **没有持久磁盘**（文件系统是临时的），实例休眠/重新部署后
文件型 H2 的数据一样会丢。与其"假装持久化"，不如显式设计为：

- `jdbc:h2:mem:demo` + `create-drop`：每次启动都是全新、确定的状态；
- `DemoDataInitializer`（CommandLineRunner）每次启动重建 VIP 测试账号，
  保证面试官任何时候打开都能登录演示；
- 正常注册流程保留，新账号默认 USER → 访问资源 B 403，对比效果稳定可复现。

收益：无残留数据、演示状态一致、免费额度内不依赖任何持久化服务。
代价：重启后注册用户消失——对演示是特性而非缺陷。若将来要持久化，
把数据源 URL 换成托管 Postgres 即可，业务代码零改动。

### LLM 违规判断的降级策略：为什么选 fail-open（放行 + 标记）

异常矩阵（实现在 `ModerationServiceImpl` 类注释中）：

| 异常 | 处理 |
| --- | --- |
| 连接/读超时 | 重试 1 次 → 降级放行 |
| 429 限流 | 不重试（重试只会火上浇油）→ 降级放行 |
| 5xx / 网络错误 | 重试 1 次 → 降级放行 |
| 4xx（Key 错等） | 不重试（配置问题）→ 降级放行 + ERROR 日志 |
| JSON 解析失败 | 重试 1 次 → 降级放行 |

选择 fail-open 的理由：

1. **安全底线不在 LLM 这里**。本 Demo 的硬性安全约束是资源 B 的后端强制鉴权，
   它完全不依赖 LLM 结果——LLM 挂了不影响 403，底线不破；
2. 题目明确"违规判断准确率不做严格要求"，它属于体验/风控增强，不是系统生死线；
   为了它让注册整体瘫痪是本末倒置；
3. "放行"不等于"放任"：降级用户带 `PENDING_REVIEW` 标记，每次调用都落
   `moderation_logs`，可追溯、可人工复核；
4. 如果将来业务要求严格合规，把降级策略换成 fail-closed（拒绝 + 提示重试）
   只需要改 `AuthService` 一处分支。

### 其他设计点

- **限流**：注册 10 次/分、登录 30 次/分（IP + 固定窗口，内存实现）；
  只保护 register/login，因为注册会触发 LLM 调用（防 Key 被刷爆）；
  两个计数器独立，登录突发不会挤占注册配额。
- **异常与错误码**：所有错误返回统一 `{code, message}` JSON，
  前端 Axios 拦截器统一处理 401/403/429/400，避免"裸 403 白屏"。
- **密钥管理**：`JWT_SECRET`、`LLM_API_KEY` 等全部走环境变量，
  仓库只有 `.env.example`，已巡检确认无真实密钥入库。

---

## ③ 用了什么 AI coding 工具、大概花了多少 token、什么部分花 token 最多

> 以下为结构模板，token 数字请用 Codex 侧的真实用量替换后再提交。

本次开发全程使用 **Codex（GPT-5 系编码代理）** 作为 AI 编程搭档，
覆盖：需求拆解、代码实现、测试编写、部署文档、验收脚本与最终文档整理。

- **总 token 消耗**：约 [待填写] token（含输入+输出）。
- **花费最多的部分**：[待填写，例如"阶段 2 后端实现与集成测试调试验证"，
  因为涉及 JWT/Spring Security 链路和降级/限流等边界场景的反复测试]。
- **次多**：[待填写，例如"阶段 4/4.5 部署与验收脚本"，因为要针对 Render
  免费实例的冷启动、内存库重置等真实约束反复验证]。
- **最少**：[待填写，例如"阶段 0 需求对照表"，因为主要是整理而非生成]。

如何获取真实数据：Codex 桌面端会话详情/用量统计里可按会话查看 token 明细，
按"阶段 0~5 + 部署验收"汇总后填入上方占位即可。

---

## ④ 我自己时间花最多的部分

> 这一节由你（本人）补充，我给出提炼框架：挑 1-2 个"不是模型生成能替代"的环节，
> 例如：a) 理解并确认"资源 B 必须后端强制"这个考点并设计出可演示的对照路径；
> b) 手工跑 curl 验证 401/403/429 的真实响应；c) 整理 PROMPT_LOG 误判案例；
> d) 在 Render 面板配置环境变量与健康检查。
> 建议每点写 2-3 句：做了什么、踩了什么坑、为什么 AI 代替不了。

[待填写]

---

## ⑤ 我认为该场景下优先级最高的部分（及排序评估）

原判断：**资源 B 后端强制鉴权正确性 > LLM 容错兜底 > UI 体验**。

**评估结论：这个排序合理，且可以从三个角度把它讲得更硬。**

1. **资源 B 是唯一"一票否决"项**。题目要求"默认禁止访问 B"，且面试官大概率
   会绕过前端直接打接口验证。这件事是二元的：后端拒绝 = 通过，后端放行 = 全盘失败，
   没有任何 UI 层努力能补偿。它同时是"后端鉴权能力"的直接证据，属于安全底线，
   优先级最高没有争议。
2. **LLM 容错决定"演示会不会当场翻车"**。注册是演示的第一现场，LLM 服务
   恰恰是最不可控的外部依赖（超时/限流/Key 问题随时可能发生）。容错做不好，
   面试官第一次点注册就可能看到 500 或卡死——观感是灾难性的。但它本质是
   "必须不瘫痪"的鲁棒性要求，技术难度和判定标准都低于"正确强制鉴权"，
   所以排第二。
3. **UI 体验影响"简单但不简陋"的印象分，但不影响功能判定**。在面试官眼里，
   UI 是"完整度"的加分项：注册页实时反馈、403 友好提示、loading/error 状态，
   这些都是题目明说"不能简陋"的体现。它排最后，是因为它不改变任何
   通过/不通过的硬结论，但投入产出比仍然很高（用成熟组件库即可达标）。

**补充一个容易被忽略的隐藏项**：接口限流 + 密钥不进仓库 + 内存库种子数据
这组"工程卫生"工作在优先级上可以认为介于第 2、3 项之间——面试官未必逐条验证，
但一旦看到（比如发现环境变量管理或限流），会明显提升"这人不只是会写 CRUD"
的印象。

---

## 附录 A：验收证据

### 本地集成测试

```text
Tests run: 16, Failures: 0, Errors: 0, Skipped: 0
```

覆盖：注册/登录/重复名 409/违规名 400/密码错误 401/资源 A 200/
匿名 401、普通 403、VIP 200/LMM 降级（down、超时、连接失败）/
限流 429 与注册-登录计数独立/非法 JSON 400。

### 生产验收脚本输出（部署后粘贴）

```text
[部署完成后运行以下命令，把输出粘贴到这里：
BASE_URL=https://<你的应用>.onrender.com bash scripts/verify-api.sh
RUN_DOWNGRADE_TEST=1 BASE_URL=https://<你的应用>.onrender.com bash scripts/verify-api.sh]
```

### 本地实测输出（2026-08-28，端口 18080）

normal 模式：PASS=10 FAIL=0；down 模式（RUN_DOWNGRADE_TEST=1）：PASS=14 FAIL=0。
详见仓库提交历史与 `deploy/DEPLOY.md` §7。

## 附录 B：LLM Prompt 调试心得索引

完整的"每版 prompt 思路 / 误判案例 / 怎么改"见 [PROMPT_LOG.md](PROMPT_LOG.md)：

- v0.1：结构化 JSON 输出 + 宽松默认 + 明确违规类别；mock 基准 22/22 通过，
  发现 `你是傻X`（谐音/变体）mock 词表漏判 → 这正是接真实 LLM 后的重点回归样本；
- 约定：每次调整 prompt 必须先在 PROMPT_LOG.md 记录（版本/日期/改动/为什么改/
  预期/观察），不事后补。
