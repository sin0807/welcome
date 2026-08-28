package com.example.demo.common;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * 健康检查：部署后 curl /api/health 确认服务与数据库就绪，
 * 演示当天也可以先探活再开始，避免冷启动误判为"挂了"。
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;

    public HealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public Map<String, Object> health() {
        boolean dbUp = Boolean.TRUE.equals(
                jdbcTemplate.query("SELECT 1", rs -> rs.next() && rs.getInt(1) == 1));
        return Map.of(
                "status", "UP",
                "db", dbUp ? "UP" : "DOWN",
                "timestamp", Instant.now().toString());
    }
}
