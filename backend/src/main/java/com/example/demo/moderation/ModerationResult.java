package com.example.demo.moderation;

/** ModerationService 的统一输出：决策 + 原因 + 耗时 + 错误信息（用于日志与调试心得）。 */
public record ModerationResult(Decision decision, String reason, Long latencyMs, String errorMessage) {

    public static ModerationResult allow(long latencyMs) {
        return new ModerationResult(Decision.ALLOW, "通过", latencyMs, null);
    }

    public static ModerationResult flag(String reason, long latencyMs) {
        return new ModerationResult(Decision.FLAG, reason, latencyMs, null);
    }

    public static ModerationResult degraded(String reason, long latencyMs, String errorMessage) {
        return new ModerationResult(Decision.DEGRADED_ALLOW, reason, latencyMs, errorMessage);
    }
}
