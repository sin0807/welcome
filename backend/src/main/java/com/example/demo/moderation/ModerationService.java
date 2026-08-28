package com.example.demo.moderation;

/**
 * 注册名违规判断服务。模型/API 通过配置切换（openai / mock），
 * 对调用方只暴露一个方法，业务层不感知底层是哪个 LLM。
 */
public interface ModerationService {

    ModerationResult check(String username);
}
