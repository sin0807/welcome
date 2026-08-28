package com.example.demo.moderation;

public enum Decision {
    /** 判断通过，正常注册 */
    ALLOW,
    /** 判断疑似违规，拒绝注册并返回原因 */
    FLAG,
    /** LLM 异常时按降级策略放行（fail-open），注册成功但标记 PENDING_REVIEW */
    DEGRADED_ALLOW
}
