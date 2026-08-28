package com.example.demo.auth;

/** 返回给前端的用户信息（绝不返回 passwordHash）。 */
public record UserDto(String username, String role, String moderationStatus) {}
