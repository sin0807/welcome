package com.example.demo.resource;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * 资源 A：登录后即可访问（Mock 数据）。
 * 这里不写权限判断：规则在 SecurityConfig（authenticated），Controller 只负责返回数据。
 */
@RestController
@RequestMapping("/api/resource-a")
public class ResourceAController {

    @GetMapping
    public Map<String, Object> access(Authentication auth) {
        return Map.of(
                "resource", "A",
                "message", "欢迎访问资源A（登录即可访问）",
                "user", auth.getName(),
                "accessible", true,
                "timestamp", Instant.now().toString());
    }
}
