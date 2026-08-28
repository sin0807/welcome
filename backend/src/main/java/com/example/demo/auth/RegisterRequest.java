package com.example.demo.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 为什么用户名允许中文：面试官要用"中文违规词"触发 LLM 判断，
 * 如果只允许英文数字就测不出效果。长度 2-20，前后端同一套规则。
 */
public record RegisterRequest(
        @NotBlank(message = "用户名不能为空")
        @Pattern(regexp = "^[a-zA-Z0-9_\\u4e00-\\u9fa5]{2,20}$",
                message = "用户名需为 2-20 位字母/数字/下划线/中文")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(min = 8, max = 64, message = "密码长度需为 8-64 位")
        String password) {}
