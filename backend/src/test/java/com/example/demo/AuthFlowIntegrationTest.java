package com.example.demo;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 端到端集成测试：注册/登录/JWT/资源A/资源B 的完整鉴权链路。
 * 资源 B 的三态断言（匿名 401 / 普通用户 403 / VIP 200）就是"后端强制鉴权"的自动化证明。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
// 本类专注鉴权流程，注册次数较多（8+ 次），放宽注册限流阈值避免互相干扰；
// 限流逻辑本身由 RateLimitTest 单独覆盖。
@TestPropertySource(properties = "app.ratelimit.register-per-minute=100")
class AuthFlowIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    private String register(String username, String password) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", username, "password", password));
        String resp = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).path("token").asText();
    }

    private String login(String username, String password) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", username, "password", password));
        String resp = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).path("token").asText();
    }

    // ---------- 注册 / 登录 ----------

    @Test
    void register_shouldReturnTokenAndDefaultUserRole() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", "alice2026", "password", "pass1234"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.username").value("alice2026"))
                .andExpect(jsonPath("$.user.role").value("USER")) // 默认只能是 USER，绝不可能是 VIP
                .andExpect(jsonPath("$.user.moderationStatus").value("CLEAR"));
    }

    @Test
    void register_duplicateUsername_returns409() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", "dup_user", "password", "pass1234"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"));
    }

    @Test
    void register_flaggedUsername_returns400WithReason() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", "大傻逼", "password", "pass1234"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("USERNAME_FLAGGED"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("违规")));
    }

    @Test
    void login_success_returnsToken() throws Exception {
        register("bob_login", "pass1234");
        login("bob_login", "pass1234");
    }

    @Test
    void login_wrongPassword_returns401() throws Exception {
        register("carol_login", "pass1234");
        String body = objectMapper.writeValueAsString(Map.of("username", "carol_login", "password", "wrong-pass"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    // ---------- 资源 A ----------

    @Test
    void resourceA_anonymous_returns401() throws Exception {
        mvc.perform(get("/api/resource-a"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void resourceA_withToken_returns200() throws Exception {
        String token = register("dave_a", "pass1234");
        mvc.perform(get("/api/resource-a").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value("A"))
                .andExpect(jsonPath("$.accessible").value(true));
    }

    // ---------- 资源 B（核心考点）----------

    @Test
    void resourceB_anonymous_returns401() throws Exception {
        mvc.perform(get("/api/resource-b"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void resourceB_normalUser_returns403() throws Exception {
        String token = register("erin_b", "pass1234");
        mvc.perform(get("/api/resource-b").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void resourceB_vipUser_returns200() throws Exception {
        String token = login("vip_demo", "Vip@123456"); // 由 DemoDataInitializer 初始化
        mvc.perform(get("/api/resource-b").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value("B"))
                .andExpect(jsonPath("$.accessible").value(true));
    }

    // ---------- token 边界 ----------

    @Test
    void invalidToken_returns401() throws Exception {
        mvc.perform(get("/api/resource-b").header("Authorization", "Bearer garbage.token.here"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void expiredToken_returns401WithTokenExpiredCode() throws Exception {
        String expired = Jwts.builder()
                .subject("1")
                .claim("username", "expired_user")
                .claim("role", "VIP")
                .issuedAt(Date.from(Instant.now().minus(2, ChronoUnit.HOURS)))
                .expiration(Date.from(Instant.now().minus(1, ChronoUnit.HOURS)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
        mvc.perform(get("/api/resource-b").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    }

    @Test
    void register_invalidUsernameFormat_returns400() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", "a", "password", "pass1234"));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
