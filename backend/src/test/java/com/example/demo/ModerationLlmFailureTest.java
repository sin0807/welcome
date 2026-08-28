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
 * 真实异常路径验证：LLM 指向不可达地址（连接失败 + 重试后仍失败），
 * 注册仍必须成功且标记 PENDING_REVIEW——不依赖网络、可重复执行。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.moderation.provider=openai",
        "app.moderation.base-url=http://127.0.0.1:1",
        "app.moderation.timeout-ms=200",
        "app.moderation.max-retries=1"
})
class ModerationLlmFailureTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void register_stillWorksWhenLlmUnreachable() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", "llmdown_user", "password", "pass1234"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.moderationStatus").value("PENDING_REVIEW"));
    }
}
