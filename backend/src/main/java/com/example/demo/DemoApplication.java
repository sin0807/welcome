package com.example.demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

// 为什么排除 UserDetailsServiceAutoConfiguration：本项目是纯 JWT 无状态鉴权（JwtAuthFilter），
// 不需要 Spring Security 自动生成的内存用户；排除后启动日志也不会出现
// "Using generated security password" 噪音，避免面试官误以为还有一套隐式账号。
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan // 自动绑定 application.yml 中的 app.* 到 AppProperties
public class DemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(DemoApplication.class, args);
    }
}
