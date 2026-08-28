package com.example.demo.resource;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * 资源 B：仅 VIP 可访问（Mock 数据）。
 * ★ 本方法没有任何权限判断代码——这是刻意设计：权限规则只存在于 SecurityConfig 的
 * .hasRole("VIP")，让"谁能访问"收敛在过滤器链这一处，杜绝"某个 Controller 忘了判断"。
 */
@RestController
@RequestMapping("/api/resource-b")
public class ResourceBController {

    @GetMapping
    public Map<String, Object> access(Authentication auth) {
        return Map.of(
                "resource", "B",
                "message", "VIP 专属内容，当前账号具备资源B访问权限",
                "user", auth.getName(),
                "accessible", true,
                "timestamp", Instant.now().toString());
    }
}
