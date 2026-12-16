package com.bishe.resume.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("UT-DESENS: 本地隐私脱敏与占位回填单元测试")
class ResumeDesensitizerTest {

    private final ResumeDesensitizer desensitizer = new ResumeDesensitizer();

    @Test
    @DisplayName("UT-DESENS-01: 脱敏普通手机号、+86/连字符/空格手机号、邮箱与身份证号")
    void shouldDesensitizeAllPiiFormats() {
        String raw = """
                姓名：陈明远
                电话：138-2218-8801，备用手机 +86 139 6612 7788，联系 18812345678
                邮箱：chen.mingyuan_99@example.edu.cn
                身份证：44010620030518123X
                """;

        ResumeDesensitizer.DesensitizeResult res = desensitizer.desensitize(raw);
        String out = res.getDesensitizedText();

        assertFalse(out.contains("138-2218-8801"), "连字符手机号不得泄露");
        assertFalse(out.contains("139 6612 7788"), "空格手机号不得泄露");
        assertFalse(out.contains("18812345678"), "普通手机号不得泄露");
        assertFalse(out.contains("chen.mingyuan_99@example.edu.cn"), "邮箱不得泄露");
        assertFalse(out.contains("44010620030518123X"), "身份证号不得泄露");

        assertTrue(out.contains("[PHONE_1]"));
        assertTrue(out.contains("[PHONE_2]"));
        assertTrue(out.contains("[PHONE_3]"));
        assertTrue(out.contains("[EMAIL_1]"));
        assertTrue(out.contains("[ID_CARD_1]"));
        assertEquals("138-2218-8801", res.getPrimaryPhone());
        assertEquals("chen.mingyuan_99@example.edu.cn", res.getPrimaryEmail());
    }

    @Test
    @DisplayName("UT-DESENS-02: 占位符本地回填还原准确，未知占位符安全回退")
    void shouldRestorePlaceholdersSafely() {
        ResumeDesensitizer.DesensitizeResult res = desensitizer.desensitize("手机13800138000 邮箱test@bishe.cn");

        assertEquals("13800138000", desensitizer.restoreValue("[PHONE_1]", res.getPlaceholderMap(), ""));
        assertEquals("test@bishe.cn", desensitizer.restoreValue("[EMAIL_1]", res.getPlaceholderMap(), ""));
        assertEquals("13800138000", desensitizer.restoreValue("[PHONE_99]", res.getPlaceholderMap(), res.getPrimaryPhone()));
        assertEquals("fallback@x.com", desensitizer.restoreValue("", res.getPlaceholderMap(), "fallback@x.com"));
    }

    @Test
    @DisplayName("UT-DESENS-03: 空文本与无敏感信息文本稳定返回不报错")
    void shouldHandleBlankAndCleanText() {
        assertEquals("", desensitizer.desensitize(null).getDesensitizedText());
        assertEquals("", desensitizer.desensitize("   ").getDesensitizedText());
        String clean = "熟悉 Spring Boot、MySQL、Redis 与 Vue 3 开发";
        assertEquals(clean, desensitizer.desensitize(clean).getDesensitizedText());
    }

    @Test
    @DisplayName("UT-DESENS-04: 微信号与 QQ 号同样本地脱敏并可精确回填")
    void shouldDesensitizeWechatAndQq() {
        String raw = "联系方式：微信号：chen_dev99，QQ: 987654321";
        ResumeDesensitizer.DesensitizeResult res = desensitizer.desensitize(raw);
        String out = res.getDesensitizedText();

        assertFalse(out.contains("chen_dev99"));
        assertFalse(out.contains("987654321"));
        assertTrue(out.contains("[WECHAT_1]"));
        assertTrue(out.contains("[QQ_1]"));
        assertEquals(raw, desensitizer.restoreText(out, res.getPlaceholderMap()));
    }
}
