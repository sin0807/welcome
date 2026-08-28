package com.example.demo.config;

import com.example.demo.auth.JwtAuthFilter;
import com.example.demo.auth.JwtService;
import com.example.demo.common.ApiError;
import com.example.demo.ratelimit.RateLimitFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * 本项目的安全权威全部集中在这里，Controller 内不写任何权限判断。
     * 为什么：权限规则收敛在过滤器链，curl/Postman 直连接口也必然经过这里，
     * 前端不存在"绕过"的路径；也避免了"某个 Controller 忘了判断"的散落式漏洞。
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           JwtService jwtService,
                                           AppProperties props,
                                           ObjectMapper objectMapper) throws Exception {
        // 为什么在 filterChain 里直接 new 过滤器而不是注册成 Filter Bean：
        // Spring Boot 会自动把 Filter Bean 再注册进 Servlet 容器，导致过滤器执行两次。
        JwtAuthFilter jwtAuthFilter = new JwtAuthFilter(jwtService);
        RateLimitFilter rateLimitFilter = new RateLimitFilter(props, objectMapper);

        http
            // 为什么禁用 CSRF：无状态 JWT 场景，凭证放在 Authorization Header，不依赖 Cookie 会话，CSRF 攻击面不存在。
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .cors(Customizer.withDefaults())
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll() // CORS 预检必须放行
                .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/health").permitAll() // 健康检查不鉴权
                // 前端静态资源与 SPA 页面放行：页面本身不含数据，敏感内容都在 /api/** 后面
                .requestMatchers(HttpMethod.GET,
                        "/", "/index.html", "/favicon.ico", "/assets/**",
                        "/login", "/register", "/dashboard").permitAll()
                .requestMatchers("/api/resource-a/**").authenticated()
                // ★ 核心考点：资源 B 的权限规则只在这里声明。新注册用户只有 USER 角色，
                //   所以默认 403；测试账号有 VIP 角色才能 200。
                .requestMatchers("/api/resource-b/**").hasRole("VIP")
                .anyRequest().authenticated())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> writeJson(res, 401, objectMapper,
                    new ApiError("EXPIRED".equals(req.getAttribute("auth_error")) ? "TOKEN_EXPIRED" : "UNAUTHORIZED",
                        "登录已失效或未登录，请先登录")))
                .accessDeniedHandler((req, res, ex) -> writeJson(res, 403, objectMapper,
                    new ApiError("FORBIDDEN", "当前账号无权访问该资源"))))
            // 限流先于鉴权执行：未登录的暴力请求也要被挡，防止打爆 LLM Key。
            // 注意：addFilterBefore 的参照类必须是 Spring Security 标准过滤器
            //（否则报 "does not have a registered order"），自定义过滤器之间按注册顺序排列。
            .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static void writeJson(jakarta.servlet.http.HttpServletResponse res, int status,
                                  ObjectMapper objectMapper, ApiError body) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(res.getWriter(), body);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // 为什么 BCrypt：自带盐 + 慢哈希，Spring Security 默认推荐，不要用明文/MD5/SHA 这类可逆或快速哈希
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(AppProperties props) {
        // 为什么白名单而不是 "*"：携带 Authorization Header 时 CORS 规范禁止通配符，
        // 白名单还能避免任意站点跨域借用已登录用户状态发请求。
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOrigins(props.cors().allowedOrigins());
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("*"));
        cfg.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cfg);
        return source;
    }
}
