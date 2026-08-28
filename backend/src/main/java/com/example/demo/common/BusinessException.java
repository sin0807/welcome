package com.example.demo.common;

import org.springframework.http.HttpStatus;

/** 业务规则异常：由 GlobalExceptionHandler 统一转换为对应 HTTP 状态码 + 结构化 JSON。 */
public class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public BusinessException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
