package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.RedisConnectionCommands;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/health")
@RequiredArgsConstructor
public class HealthController {
    private final StringRedisTemplate redisTemplate;
    private final JdbcTemplate jdbcTemplate;

    @GetMapping
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> info = new LinkedHashMap<>();
        boolean dbUp = true;
        try {
            Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            dbUp = (one != null && one == 1);
            info.put("mysql", dbUp ? "UP" : "DEGRADED");
        } catch (Exception e) {
            dbUp = false;
            log.warn("Health check MySQL degraded: {}", e.getMessage());
            info.put("mysql", "DEGRADED");
        }
        try {
            // Properly executes inside managed Redis connection callback without leaking connections
            String pong = redisTemplate.execute((RedisCallback<String>) RedisConnectionCommands::ping);
            info.put("redis", pong != null ? pong : "DEGRADED");
        } catch (Exception e) {
            log.warn("Health check Redis degraded: {}", e.getMessage());
            info.put("redis", "DEGRADED");
        }
        info.put("status", dbUp ? "UP" : "DEGRADED");
        info.put("time", LocalDateTime.now().toString());
        return ApiResponse.ok(info);
    }
}
