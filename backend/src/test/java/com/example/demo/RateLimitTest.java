package com.example.demo;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 限流验证：把注册阈值临时压到 3 次/分。
 * 核心断言：注册打满配额后，登录依然正常——register/login 各用独立计数器，
 * 登录突发不能挤占注册配额（否则"没刷注册却 429"，行为与配置语义不符）。
 * 用独立配置类避免影响其他测试的注册次数。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.ratelimit.register-per-minute=3")
class RateLimitTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registerAndLoginLimitsAreIndependent() throws Exception {
        // 1) 打满注册配额：3 次成功
        for (int i = 1; i <= 3; i++) {
            String body = objectMapper.writeValueAsString(Map.of("username", "rl_user_" + i, "password", "pass1234"));
            mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isCreated());
        }

        // 2) 第 4 次注册必须 429
        String body4 = objectMapper.writeValueAsString(Map.of("username", "rl_user_4", "password", "pass1234"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body4))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        // 3) 注册配额已满，但登录走独立计数器，仍必须成功
        String loginBody = objectMapper.writeValueAsString(Map.of("username", "vip_demo", "password", "Vip@123456"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk());
    }
}
