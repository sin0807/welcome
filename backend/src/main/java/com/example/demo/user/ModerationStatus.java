package com.example.demo.user;

/**
 * LLM 违规判断的结果标记，与 role 解耦：
 * 资源 B 的权限只看 role，不看这里的标记——"疑似违规"不影响"能不能访问 B"。
 */
public enum ModerationStatus {
    /** 判断通过 */
    CLEAR,
    /** 判断疑似违规（注册被拒绝，不会落库为 FLAGGED 用户） */
    FLAGGED,
    /** LLM 异常时降级放行的用户，等待人工复核 */
    PENDING_REVIEW
}
