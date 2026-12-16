package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.dto.SkillDictRequest;
import com.bishe.resume.entity.SkillAlias;
import com.bishe.resume.entity.SkillDict;
import com.bishe.resume.mapper.SkillAliasMapper;
import com.bishe.resume.mapper.SkillDictMapper;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class SkillNormalizationService {
    private static final Pattern ASCII_KEY_PATTERN = Pattern.compile("^[a-z0-9.+#/-]+$");
    private static final Pattern GO_EXPLICIT_PATTERN = Pattern.compile(
            "(?<![A-Za-z0-9])(Golang|golang|Go\\s*语言|Go\\s*后端|Go\\s*全栈|Go\\s*开发|GO)(?![A-Za-z0-9])|(?<![A-Za-z0-9_])Go(?![a-z0-9_])");
    private static final Pattern GO_ENGLISH_PHRASE_PATTERN = Pattern.compile(
            "\\bGo\\s+(to|live|beyond|ahead|through|with|into|global|market|further)\\b");
    private static final Set<String> SHORT_ASCII_ALLOWLIST = Set.of("js", "ts", "vue", "c#", "c++");

    private final SkillDictMapper skillDictMapper;
    private final SkillAliasMapper skillAliasMapper;

    private record DictSnapshot(
            Map<Long, SkillDict> idToSkill,
            Map<String, SkillDict> aliasToSkill,
            Map<String, Pattern> asciiPatterns
    ) {}

    private volatile DictSnapshot snapshot = new DictSnapshot(Map.of(), Map.of(), Map.of());

    @Data
    public static class NormalizedSkill {
        private Long skillId;
        private String rawName;
        private String normalizedName;
        private String category;
        private BigDecimal weight;
    }

    @PostConstruct
    public void reloadCache() {
        List<SkillDict> dicts = skillDictMapper.selectList(null);
        List<SkillAlias> aliases = skillAliasMapper.selectList(null);

        Map<Long, SkillDict> byId = new HashMap<>();
        Map<String, SkillDict> byKey = new HashMap<>();

        for (SkillDict d : dicts) {
            byId.put(d.getId(), d);
            byKey.put(cleanKey(d.getCanonicalName()), d);
            byKey.put(d.getCanonicalName().trim().toLowerCase(Locale.ROOT), d);
        }
        for (SkillAlias a : aliases) {
            SkillDict d = byId.get(a.getSkillId());
            if (d != null && a.getAliasName() != null) {
                byKey.put(a.getAliasName().trim().toLowerCase(Locale.ROOT), d);
                byKey.put(cleanKey(a.getAliasName()), d);
            }
        }
        Map<String, Pattern> compiledAscii = new HashMap<>();
        for (String key : byKey.keySet()) {
            if (key.length() >= 2 && ASCII_KEY_PATTERN.matcher(key).matches()) {
                compiledAscii.put(key, Pattern.compile("(?<![a-z0-9])" + Pattern.quote(key) + "(?![a-z0-9])"));
            }
        }
        // Atomic immutable reference swap eliminates race window and avoids regex compilation on hot path
        this.snapshot = new DictSnapshot(
                Collections.unmodifiableMap(byId),
                Collections.unmodifiableMap(byKey),
                Collections.unmodifiableMap(compiledAscii)
        );
        log.info("Loaded {} standard skills, {} lookup keys, and {} precompiled ASCII patterns into skill cache",
                dicts.size(), byKey.size(), compiledAscii.size());
    }

    public NormalizedSkill normalize(String raw) {
        DictSnapshot snap = this.snapshot;
        Map<String, SkillDict> aliasMap = snap.aliasToSkill();
        Map<String, Pattern> patterns = snap.asciiPatterns();

        NormalizedSkill res = new NormalizedSkill();
        String trimmed = raw == null ? "" : raw.trim();
        res.setRawName(trimmed);
        if (trimmed.isEmpty()) {
            res.setNormalizedName("");
            res.setCategory("GENERAL");
            res.setWeight(BigDecimal.ONE);
            return res;
        }
        SkillDict matched = aliasMap.get(trimmed.toLowerCase(Locale.ROOT));
        if (matched == null) {
            matched = aliasMap.get(cleanKey(trimmed));
        }
        // Fallback: longest standard skill/alias contained in verbose phrases (e.g. "薪酬绩效体系" -> "薪酬绩效", "OKR/KPI考核" -> "OKR/KPI")
        if (matched == null && trimmed.length() >= 3) {
            String lower = trimmed.toLowerCase(Locale.ROOT);
            int bestLen = 0;
            for (Map.Entry<String, SkillDict> e : aliasMap.entrySet()) {
                String k = e.getKey();
                if (k.length() < 2) continue;
                Pattern asciiP = patterns.get(k);
                if (asciiP != null && k.length() < 3) continue;
                boolean hit = asciiP != null ? asciiP.matcher(lower).find() : lower.contains(k);
                if (hit && k.length() > bestLen) {
                    bestLen = k.length();
                    matched = e.getValue();
                }
            }
        }
        if (matched != null) {
            res.setSkillId(matched.getId());
            res.setNormalizedName(matched.getCanonicalName());
            res.setCategory(matched.getCategory());
            res.setWeight(matched.getHotWeight() == null ? BigDecimal.ONE : matched.getHotWeight());
        } else {
            res.setSkillId(null);
            res.setNormalizedName(trimmed);
            res.setCategory("GENERAL");
            res.setWeight(BigDecimal.ONE);
        }
        return res;
    }

    private static final Set<String> FREE_TEXT_AMBIGUOUS_KEYS = Set.of(
            "can", "go", "c", "r", "er", "od", "td", "ad", "ie", "os", "ip", "pr", "bd",
            "mp", "sw", "ug", "cv", "dl", "ml", "bi", "hr", "qa", "qc", "tax", "brand",
            "sales", "growth", "lean", "招聘", "薪酬", "绩效", "薪酬福利"
    );

    /**
     * Rule-based skill extraction from arbitrary text using the dictionary (used as fallback or supplement).
     */
    public List<NormalizedSkill> extractFromText(String text) {
        if (text == null || text.isBlank()) return Collections.emptyList();
        DictSnapshot snap = this.snapshot;
        Map<String, SkillDict> aliasMap = snap.aliasToSkill();
        Map<String, Pattern> patterns = snap.asciiPatterns();

        String lower = text.toLowerCase(Locale.ROOT);
        Map<String, NormalizedSkill> found = new LinkedHashMap<>();

        // Special case for Go language: require explicit Golang / Go语言 / capitalized Go token (not lowercase English verb "go to")
        SkillDict goDict = aliasMap.get("golang") != null ? aliasMap.get("golang") : aliasMap.get("go");
        if (goDict != null && GO_EXPLICIT_PATTERN.matcher(text).find()) {
            // Exclude common English Title-Case phrases like "Go to", "Go live", "Go beyond", "Go market"
            if (!GO_ENGLISH_PHRASE_PATTERN.matcher(text).find() || lower.contains("golang")) {
                NormalizedSkill ns = new NormalizedSkill();
                ns.setSkillId(goDict.getId());
                ns.setRawName(goDict.getCanonicalName());
                ns.setNormalizedName(goDict.getCanonicalName());
                ns.setCategory(goDict.getCategory());
                ns.setWeight(goDict.getHotWeight());
                found.put(goDict.getCanonicalName(), ns);
            }
        }

        for (Map.Entry<String, SkillDict> entry : aliasMap.entrySet()) {
            String key = entry.getKey();
            if (key.length() < 2 || FREE_TEXT_AMBIGUOUS_KEYS.contains(key)) continue;
            Pattern asciiP = patterns.get(key);
            boolean hit;
            if (asciiP != null) {
                if (key.length() < 3 && !SHORT_ASCII_ALLOWLIST.contains(key)) continue;
                hit = asciiP.matcher(lower).find();
            } else {
                hit = lower.contains(key);
            }
            if (hit) {
                SkillDict d = entry.getValue();
                found.computeIfAbsent(d.getCanonicalName(), k -> {
                    NormalizedSkill ns = new NormalizedSkill();
                    ns.setSkillId(d.getId());
                    ns.setRawName(d.getCanonicalName());
                    ns.setNormalizedName(d.getCanonicalName());
                    ns.setCategory(d.getCategory());
                    ns.setWeight(d.getHotWeight());
                    return ns;
                });
            }
        }
        return new ArrayList<>(found.values());
    }

    public List<Map<String, Object>> listAllWithAliases(String keyword, String category) {
        LambdaQueryWrapper<SkillDict> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.like(SkillDict::getCanonicalName, keyword.trim());
        }
        if (category != null && !category.isBlank()) {
            qw.eq(SkillDict::getCategory, category.trim().toUpperCase(Locale.ROOT));
        }
        qw.orderByDesc(SkillDict::getHotWeight).orderByAsc(SkillDict::getId);
        List<SkillDict> dicts = skillDictMapper.selectList(qw);
        List<SkillAlias> allAliases = skillAliasMapper.selectList(null);
        Map<Long, List<String>> aliasMap = new HashMap<>();
        for (SkillAlias a : allAliases) {
            aliasMap.computeIfAbsent(a.getSkillId(), k -> new ArrayList<>()).add(a.getAliasName());
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (SkillDict d : dicts) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", d.getId());
            item.put("canonicalName", d.getCanonicalName());
            item.put("category", d.getCategory());
            item.put("description", d.getDescription());
            item.put("hotWeight", d.getHotWeight());
            item.put("aliases", aliasMap.getOrDefault(d.getId(), Collections.emptyList()));
            result.add(item);
        }
        return result;
    }

    @Transactional
    public SkillDict createOrUpdate(Long id, SkillDictRequest req) {
        SkillDict entity;
        if (id == null) {
            Long dup = skillDictMapper.selectCount(new LambdaQueryWrapper<SkillDict>()
                    .eq(SkillDict::getCanonicalName, req.getCanonicalName().trim()));
            if (dup > 0) throw new BusinessException(400, "该标准技能已存在");
            entity = new SkillDict();
        } else {
            entity = skillDictMapper.selectById(id);
            if (entity == null) throw new BusinessException(404, "技能不存在");
        }
        entity.setCanonicalName(req.getCanonicalName().trim());
        entity.setCategory(req.getCategory().trim().toUpperCase(Locale.ROOT));
        entity.setDescription(req.getDescription() == null ? "" : req.getDescription().trim());
        entity.setHotWeight(req.getHotWeight() == null ? BigDecimal.ONE : req.getHotWeight());
        if (id == null) {
            skillDictMapper.insert(entity);
        } else {
            skillDictMapper.updateById(entity);
            skillAliasMapper.delete(new LambdaQueryWrapper<SkillAlias>().eq(SkillAlias::getSkillId, id));
        }

        Set<String> aliasSet = new LinkedHashSet<>();
        aliasSet.add(entity.getCanonicalName().toLowerCase(Locale.ROOT));
        if (req.getAliases() != null) {
            for (String al : req.getAliases()) {
                if (al != null && !al.isBlank()) {
                    aliasSet.add(al.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        for (String al : aliasSet) {
            Long existAlias = skillAliasMapper.selectCount(new LambdaQueryWrapper<SkillAlias>()
                    .eq(SkillAlias::getAliasName, al));
            if (existAlias == 0) {
                SkillAlias sa = new SkillAlias();
                sa.setSkillId(entity.getId());
                sa.setAliasName(al);
                skillAliasMapper.insert(sa);
            }
        }
        reloadCache();
        return entity;
    }

    @Transactional
    public void deleteSkill(Long id) {
        skillAliasMapper.delete(new LambdaQueryWrapper<SkillAlias>().eq(SkillAlias::getSkillId, id));
        skillDictMapper.deleteById(id);
        reloadCache();
    }

    private String cleanKey(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\\s\\-_]+", "");
    }
}
