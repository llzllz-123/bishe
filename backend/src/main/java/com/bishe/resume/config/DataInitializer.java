package com.bishe.resume.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.entity.SysUser;
import com.bishe.resume.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Seeds default demo account BCrypt hashes ONLY when enabled via property AND only for uninitialized/placeholder hashes
 * (unless app.demo.force-reset-passwords=true), preventing accidental overwrite of user-changed passwords on restart.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo.seed-passwords", havingValue = "true", matchIfMissing = true)
public class DataInitializer implements CommandLineRunner {
    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.demo.force-reset-passwords:false}")
    private boolean forceResetPasswords;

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
            if (u == null) continue;
            String hash = u.getPasswordHash();
            boolean isValidBcrypt = hash != null && hash.length() == 60
                    && (hash.startsWith("$2a$") || hash.startsWith("$2b$") || hash.startsWith("$2y$"));
            if (!isValidBcrypt || (forceResetPasswords && !passwordEncoder.matches("123456", hash))) {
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
