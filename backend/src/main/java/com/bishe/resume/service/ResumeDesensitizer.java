package com.bishe.resume.service;

import lombok.Data;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local privacy desensitizer: extracts sensitive PII (phone, email, ID card) locally
 * and replaces them with placeholders before calling external LLM APIs.
 */
@Component
public class ResumeDesensitizer {
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?<!\\d)((?:\\+?86[\\s\\-]?)?1[3-9]\\d[\\s\\-]?\\d{4}[\\s\\-]?\\d{4})(?!\\d)");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}");
    private static final Pattern ID_CARD_PATTERN = Pattern.compile("(?<!\\d)([1-9]\\d{5}(19|20)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])\\d{3}[0-9Xx])(?!\\d)");

    @Data
    public static class DesensitizeResult {
        private String desensitizedText;
        private Map<String, String> placeholderMap = new LinkedHashMap<>();
        private String primaryPhone = "";
        private String primaryEmail = "";
    }

    public DesensitizeResult desensitize(String rawText) {
        DesensitizeResult res = new DesensitizeResult();
        if (rawText == null || rawText.isBlank()) {
            res.setDesensitizedText("");
            return res;
        }
        String text = rawText;

        // 1. ID Card
        Matcher idm = ID_CARD_PATTERN.matcher(text);
        StringBuffer sbId = new StringBuffer();
        int idIdx = 1;
        while (idm.find()) {
            String val = idm.group(1);
            String ph = "[ID_CARD_" + idIdx++ + "]";
            res.getPlaceholderMap().put(ph, val);
            idm.appendReplacement(sbId, Matcher.quoteReplacement(ph));
        }
        idm.appendTail(sbId);
        text = sbId.toString();

        // 2. Phone
        Matcher pm = PHONE_PATTERN.matcher(text);
        StringBuffer sbPhone = new StringBuffer();
        int pIdx = 1;
        while (pm.find()) {
            String val = pm.group(1);
            if (res.getPrimaryPhone().isEmpty()) res.setPrimaryPhone(val);
            String ph = "[PHONE_" + pIdx++ + "]";
            res.getPlaceholderMap().put(ph, val);
            pm.appendReplacement(sbPhone, Matcher.quoteReplacement(ph));
        }
        pm.appendTail(sbPhone);
        text = sbPhone.toString();

        // 3. Email
        Matcher em = EMAIL_PATTERN.matcher(text);
        StringBuffer sbEmail = new StringBuffer();
        int eIdx = 1;
        while (em.find()) {
            String val = em.group();
            if (res.getPrimaryEmail().isEmpty()) res.setPrimaryEmail(val);
            String ph = "[EMAIL_" + eIdx++ + "]";
            res.getPlaceholderMap().put(ph, val);
            em.appendReplacement(sbEmail, Matcher.quoteReplacement(ph));
        }
        em.appendTail(sbEmail);

        res.setDesensitizedText(sbEmail.toString());
        return res;
    }

    public String restoreValue(String value, Map<String, String> map, String fallback) {
        if (value == null || value.isBlank()) return fallback == null ? "" : fallback;
        String out = value.trim();
        if (map != null) {
            for (Map.Entry<String, String> e : map.entrySet()) {
                out = out.replace(e.getKey(), e.getValue());
            }
        }
        if (out.startsWith("[PHONE_") || out.startsWith("[EMAIL_")) {
            return fallback == null ? "" : fallback;
        }
        return out;
    }
}
