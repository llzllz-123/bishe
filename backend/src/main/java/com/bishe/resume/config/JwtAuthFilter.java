package com.bishe.resume.config;

import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.entity.SysUser;
import com.bishe.resume.mapper.SysUserMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {
    public static final String USER_DISABLED_KEY_PREFIX = "auth:disabled:";
    public static final String USER_ACTIVE_KEY_PREFIX = "auth:active:";
    public static final String TOKEN_REVOKED_KEY_PREFIX = "auth:revoked:";

    private final JwtUtil jwtUtil;
    private final StringRedisTemplate redisTemplate;
    private final SysUserMapper sysUserMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = resolveToken(request);
        if (token != null && !token.isBlank()) {
            try {
                if (isTokenRevoked(token)) {
                    SecurityContextHolder.clearContext();
                } else {
                    CurrentUser user = jwtUtil.parseToken(token);
                    if (isUserDisabled(user.getUserId())) {
                        SecurityContextHolder.clearContext();
                    } else {
                        var auth = new UsernamePasswordAuthenticationToken(
                                user,
                                null,
                                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))
                        );
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    }
                }
            } catch (Exception ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Only accept JWT via Authorization Bearer header (never via URL query parameter).
     */
    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        return null;
    }

    private boolean isTokenRevoked(String token) {
        try {
            String key = TOKEN_REVOKED_KEY_PREFIX + JsonUtil.sha256(token).substring(0, 24);
            return Boolean.TRUE.equals(redisTemplate.hasKey(key));
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean isUserDisabled(Long userId) {
        if (userId == null) return true;
        String disabledKey = USER_DISABLED_KEY_PREFIX + userId;
        String activeKey = USER_ACTIVE_KEY_PREFIX + userId;
        try {
            if (Boolean.TRUE.equals(redisTemplate.hasKey(disabledKey))) {
                return true;
            }
            if (Boolean.TRUE.equals(redisTemplate.hasKey(activeKey))) {
                return false;
            }
        } catch (Exception ignored) {
            // Fall through to DB check
        }
        SysUser dbUser = sysUserMapper.selectById(userId);
        boolean disabled = (dbUser == null || dbUser.getStatus() == null || dbUser.getStatus() != 1);
        try {
            if (disabled) {
                redisTemplate.opsForValue().set(disabledKey, "1", Duration.ofHours(72));
                redisTemplate.delete(activeKey);
            } else {
                redisTemplate.opsForValue().set(activeKey, "1", Duration.ofMinutes(5));
            }
        } catch (Exception ignored) {}
        return disabled;
    }
}
