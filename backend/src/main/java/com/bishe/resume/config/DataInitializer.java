package com.bishe.resume.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.entity.SysUser;
import com.bishe.resume.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {
    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;

    private static final List<String> DEMO_ACCOUNTS = List.of(
            "admin", "hr_gz", "hr_sz", "hr_hz",
            "student1", "student2", "student3", "student4", "student5", "student6"
    );

    @Override
    public void run(String... args) {
        int updated = 0;
        for (String username : DEMO_ACCOUNTS) {
            SysUser u = sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getUsername, username));
            if (u != null && !passwordEncoder.matches("123456", u.getPasswordHash())) {
                u.setPasswordHash(passwordEncoder.encode("123456"));
                sysUserMapper.updateById(u);
                updated++;
            }
        }
        if (updated > 0) {
            log.info("Initialized BCrypt password hash for {} demo accounts (default password: 123456)", updated);
        }
    }
}
