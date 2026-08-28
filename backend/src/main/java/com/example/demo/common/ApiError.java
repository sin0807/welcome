package com.example.demo.common;

/**
 * 统一错误响应体：{code, message}。
 * 为什么统一：前端拦截器只需要处理一种错误结构；面试官用 Postman 也能直接断言 code 字段。
 */
public record ApiError(String code, String message) {}
