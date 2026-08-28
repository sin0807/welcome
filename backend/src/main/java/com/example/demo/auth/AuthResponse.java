package com.example.demo.auth;

/** 注册/登录成功响应：token + 用户信息。 */
public record AuthResponse(String token, UserDto user) {}
