package com.iooi.dash.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class ApiAdvice {

    private static final Logger log = LoggerFactory.getLogger(ApiAdvice.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> handleApi(ApiException e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", safe(e.getMessage())));
    }

    @ExceptionHandler(CalDavException.class)
    public ResponseEntity<Map<String, Object>> handleCalDav(CalDavException e) {
        return ResponseEntity.badRequest().body(Map.of("error", safe(e.getMessage())));
    }

    @ExceptionHandler({
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<Map<String, Object>> handleBadParam(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("error", "参数错误"));
    }

    @ExceptionHandler(java.io.IOException.class)
    public ResponseEntity<Map<String, Object>> handleIo(java.io.IOException e) {
        log.warn("io error: {}", e.toString());
        return ResponseEntity.badRequest().body(Map.of("error", "无法连接 iCloud，请检查服务器网络"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleOther(Exception e) {
        log.error("unhandled error", e);
        return ResponseEntity.internalServerError().body(Map.of("error", "服务器内部错误"));
    }

    private String safe(String msg) {
        return msg == null || msg.isBlank() ? "请求失败" : msg;
    }
}