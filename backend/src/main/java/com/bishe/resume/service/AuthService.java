package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.config.JwtUtil;
import com.bishe.resume.dto.AuthResponse;
import com.bishe.resume.dto.LoginRequest;
import com.bishe.resume.dto.RegisterRequest;
import com.bishe.resume.entity.Company;
import com.bishe.resume.entity.SysUser;
import com.bishe.resume.mapper.CompanyMapper;
import com.bishe.resume.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {
    private static final String LOGIN_FAIL_PREFIX = "auth:login:fail:";
    private static final int MAX_LOGIN_FAILURES = 6;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(5);

    private final SysUserMapper sysUserMapper;
    private final CompanyMapper companyMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final StringRedisTemplate redisTemplate;

    public AuthResponse login(LoginRequest req) {
        String uname = req.getUsername().trim();
        String failKey = LOGIN_FAIL_PREFIX + uname.toLowerCase(Locale.ROOT);
        int currentFails = getLoginFailCount(failKey);
        if (currentFails >= MAX_LOGIN_FAILURES) {
            throw new BusinessException(429, "密码连续错误次数过多，账号已临时锁定 5 分钟，请稍后再试");
        }

        SysUser user = sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, uname));
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            int afterFails = incrementLoginFailCount(failKey);
            if (afterFails >= MAX_LOGIN_FAILURES) {
                throw new BusinessException(429, "密码连续错误次数过多，账号已临时锁定 5 分钟，请稍后再试");
            }
            throw new BusinessException(400, "用户名或密码错误");
        }
        clearLoginFailCount(failKey);
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BusinessException(403, "账号已被禁用，请联系管理员");
        }
        return buildAuthResponse(user);
    }

    private int getLoginFailCount(String key) {
        try {
            String val = redisTemplate.opsForValue().get(key);
            return val == null ? 0 : Integer.parseInt(val.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private int incrementLoginFailCount(String key) {
        try {
            Long cnt = redisTemplate.opsForValue().increment(key);
            if (cnt != null && cnt == 1L) {
                redisTemplate.expire(key, LOCK_DURATION);
            }
            return cnt == null ? 1 : cnt.intValue();
        } catch (Exception ignored) {
            return 1;
        }
    }

    private void clearLoginFailCount(String key) {
        try {
            redisTemplate.delete(key);
        } catch (Exception ignored) {}
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String role = req.getRole().trim().toUpperCase();
        if (!"STUDENT".equals(role) && !"HR".equals(role)) {
            throw new BusinessException(400, "仅支持注册学生（STUDENT）或企业HR（HR）账号");
        }
        Long exists = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, req.getUsername().trim()));
        if (exists > 0) {
            throw new BusinessException(400, "该用户名已被注册");
        }

        Long companyId = null;
        if ("HR".equals(role)) {
            String cname = req.getCompanyName() == null || req.getCompanyName().isBlank()
                    ? req.getRealName() + "所在企业"
                    : req.getCompanyName().trim();
            Company company = new Company();
            company.setName(cname);
            company.setShortName(cname.length() > 10 ? cname.substring(0, 10) : cname);
            company.setIndustry(req.getCompanyIndustry() == null || req.getCompanyIndustry().isBlank()
                    ? "互联网/软件服务" : req.getCompanyIndustry().trim());
            company.setCity(req.getCompanyCity() == null || req.getCompanyCity().isBlank()
                    ? "广州" : req.getCompanyCity().trim());
            company.setCompanyType("民营");
            company.setCompanySize("150-500人");
            companyMapper.insert(company);
            companyId = company.getId();
        }

        SysUser user = new SysUser();
        user.setUsername(req.getUsername().trim());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setRole(role);
        user.setRealName(req.getRealName().trim());
        user.setPhone(req.getPhone() == null ? "" : req.getPhone().trim());
        user.setEmail(req.getEmail() == null ? "" : req.getEmail().trim());
        user.setCompanyId(companyId);
        user.setHrTitle("HR".equals(role)
                ? (req.getHrTitle() == null || req.getHrTitle().isBlank() ? "招聘负责人" : req.getHrTitle().trim())
                : "");
        user.setStatus(1);
        sysUserMapper.insert(user);
        return buildAuthResponse(user);
    }

    public AuthResponse me(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        return buildAuthResponse(user);
    }

    private AuthResponse buildAuthResponse(SysUser user) {
        String companyName = null;
        if (user.getCompanyId() != null) {
            Company c = companyMapper.selectById(user.getCompanyId());
            if (c != null) companyName = c.getName();
        }
        CurrentUser cu = new CurrentUser(user.getId(), user.getUsername(), user.getRole(), user.getCompanyId());
        String token = jwtUtil.generateToken(cu);
        return AuthResponse.builder()
                .token(token)
                .userId(user.getId())
                .username(user.getUsername())
                .realName(user.getRealName())
                .role(user.getRole())
                .phone(user.getPhone())
                .email(user.getEmail())
                .companyId(user.getCompanyId())
                .companyName(companyName)
                .hrTitle(user.getHrTitle())
                .build();
    }
}
