package com.example.demo.ratelimit;

import com.example.demo.common.ApiError;
import com.example.demo.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 简单 IP + 固定时间窗口限流（内存实现）。
 * 为什么不上 Redis/Guava RateLimiter：单机演示场景内存实现零依赖、足够稳定；
 * 若将来多实例部署，可平滑替换为 Redis 计数器（对外行为不变）。
 * 为什么 register/login 各用独立计数器：注册会触发 LLM 调用（最需要防刷 Key），
 * 登录则只是普通鉴权；若共用计数器，登录突发会挤占注册配额，导致"明明没刷注册却 429"，
 * 行为与配置语义不符。两个窗口互不干扰：注册 10 次/分、登录 30 次/分。
 * 已知边界：固定窗口在窗口边界允许突发（如 00:59 与 01:00 各打满一次），
 * 演示场景可接受；如需更严格可换滑动窗口/令牌桶，属过度设计范畴。
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private record Window(long windowStartMillis, int count) {}

    private final ConcurrentMap<String, Window> registerWindows = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Window> loginWindows = new ConcurrentHashMap<>();
    private final int registerLimit;
    private final int loginLimit;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(AppProperties props, ObjectMapper objectMapper) {
        this.registerLimit = props.ratelimit().registerPerMinute();
        this.loginLimit = props.ratelimit().loginPerMinute();
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String path = req.getRequestURI();
        // 只保护注册/登录：注册会触发 LLM 调用，最需要防刷 Key
        return !"/api/auth/register".equals(path) && !"/api/auth/login".equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        boolean register = "/api/auth/register".equals(req.getRequestURI());
        int limit = register ? registerLimit : loginLimit;
        ConcurrentMap<String, Window> windows = register ? registerWindows : loginWindows;
        if (isLimited(windows, resolveClientIp(req), limit)) {
            res.setStatus(429);
            res.setContentType("application/json;charset=UTF-8");
            objectMapper.writeValue(res.getWriter(), new ApiError("RATE_LIMITED", "操作过于频繁，请稍后再试"));
            return;
        }
        chain.doFilter(req, res);
    }

    private boolean isLimited(ConcurrentMap<String, Window> windows, String key, int limit) {
        long now = System.currentTimeMillis();
        // compute 保证同一 key 的读-改-写原子性（单机场景足够）
        Window w = windows.compute(key, (k, old) -> {
            if (old == null || now - old.windowStartMillis() >= 60_000L) {
                return new Window(now, 1);
            }
            return new Window(old.windowStartMillis(), old.count() + 1);
        });
        return w.count() > limit;
    }

    private String resolveClientIp(HttpServletRequest req) {
        // 信任边界：只信一层反代。生产 Nginx 必须配置 proxy_set_header X-Forwarded-For $remote_addr，
        // 否则客户端可伪造 XFF 头绕过限流（此时回退到 remoteAddr 统计，不致命）。
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String first = xff.split(",")[0].trim();
            if (!first.isEmpty() && !"unknown".equalsIgnoreCase(first)) {
                return first;
            }
        }
        return req.getRemoteAddr();
    }
}
