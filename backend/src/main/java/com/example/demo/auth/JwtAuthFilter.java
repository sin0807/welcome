package com.example.demo.auth;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 从 Authorization: Bearer &lt;token&gt; 解析 JWT 并注入 SecurityContext。
 * 为什么在过滤器层做：所有受保护接口都会经过它，规则统一；
 * 解析失败时不在这里抛异常，而是由 SecurityConfig 的 AuthenticationEntryPoint 统一返回 401 JSON。
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public JwtAuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            JwtService.TokenResult result = jwtService.parse(header.substring(7));
            if (result.status() == JwtService.TokenStatus.VALID) {
                Claims claims = result.claims();
                String role = claims.get("role", String.class);
                List<SimpleGrantedAuthority> authorities = role == null
                        ? List.of()
                        : List.of(new SimpleGrantedAuthority("ROLE_" + role)); // hasRole("VIP") 匹配 ROLE_VIP
                UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                        claims.get("username", String.class), null, authorities);
                SecurityContextHolder.getContext().setAuthentication(auth);
            } else {
                // 让入口点能区分"过期"与"无效"，返回不同的 code（前端据此提示"重新登录"）
                req.setAttribute("auth_error",
                        result.status() == JwtService.TokenStatus.EXPIRED ? "EXPIRED" : "INVALID");
            }
        }
        chain.doFilter(req, res);
    }
}
