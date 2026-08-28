package com.example.demo;

import com.example.demo.moderation.ModerationLogRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LLM 故障降级验证：mode=down 时注册流程不瘫痪，且用户被标记 PENDING_REVIEW。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.moderation.mode=down")
class ModerationDownTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ModerationLogRepository logRepository;

    @Test
    void register_stillWorksAndMarksPendingReview() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", "downtest_user", "password", "pass1234"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.moderationStatus").value("PENDING_REVIEW"));

        // 降级也必须留痕（供调试与人工复核）
        assertThat(logRepository.findAll())
                .anyMatch(l -> "DEGRADED_ALLOW".equals(l.getDecision()) && "simulated down".equals(l.getErrorMessage()));
    }
}
