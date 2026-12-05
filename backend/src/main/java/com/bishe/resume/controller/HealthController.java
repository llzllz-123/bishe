package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/health")
@RequiredArgsConstructor
public class HealthController {
    private final StringRedisTemplate redisTemplate;

    @GetMapping
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("status", "UP");
        info.put("time", LocalDateTime.now().toString());
        try {
            String pong = redisTemplate.getConnectionFactory().getConnection().ping();
            info.put("redis", pong);
        } catch (Exception e) {
            info.put("redis", "DEGRADED: " + e.getMessage());
        }
        return ApiResponse.ok(info);
    }
}
