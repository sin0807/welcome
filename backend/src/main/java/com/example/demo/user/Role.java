package com.example.demo.user;

/**
 * 角色只有两个值：USER（默认，不能访问资源 B）、VIP（测试账号，能访问资源 B）。
 * 为什么用枚举单列而不是 roles 多对多表：固定两个值的演示场景，多表只增加复杂度不增加安全性。
 */
public enum Role {
    USER, VIP
}
