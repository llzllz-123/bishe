package com.bishe.resume.service;

import com.bishe.resume.entity.SkillAlias;
import com.bishe.resume.entity.SkillDict;
import com.bishe.resume.mapper.SkillAliasMapper;
import com.bishe.resume.mapper.SkillDictMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UT-SKILL: 标准技能词典同义词归一化与长短语匹配单元测试")
class SkillNormalizationServiceTest {

    @Mock
    private SkillDictMapper skillDictMapper;
    @Mock
    private SkillAliasMapper skillAliasMapper;

    private SkillNormalizationService service;

    @BeforeEach
    void setUp() {
        SkillDict sb = new SkillDict();
        sb.setId(1L);
        sb.setCanonicalName("Spring Boot");
        sb.setCategory("BACKEND");
        sb.setHotWeight(new BigDecimal("1.20"));

        SkillDict vue = new SkillDict();
        vue.setId(2L);
        vue.setCanonicalName("Vue 3");
        vue.setCategory("FRONTEND");
        vue.setHotWeight(new BigDecimal("1.10"));

        SkillDict hrPerf = new SkillDict();
        hrPerf.setId(3L);
        hrPerf.setCanonicalName("薪酬绩效");
        hrPerf.setCategory("HR_ADMIN");
        hrPerf.setHotWeight(new BigDecimal("1.00"));

        SkillAlias a1 = new SkillAlias();
        a1.setSkillId(1L);
        a1.setAliasName("springboot");

        SkillAlias a2 = new SkillAlias();
        a2.setSkillId(2L);
        a2.setAliasName("vue3");

        when(skillDictMapper.selectList(any())).thenReturn(List.of(sb, vue, hrPerf));
        when(skillAliasMapper.selectList(any())).thenReturn(List.of(a1, a2));

        service = new SkillNormalizationService(skillDictMapper, skillAliasMapper);
        service.reloadCache();
    }

    @Test
    @DisplayName("UT-SKILL-01: 别名与大小写/空格差异自动归一化")
    void shouldNormalizeAliasesAndVariants() {
        var r1 = service.normalize("SpringBoot");
        assertEquals(1L, r1.getSkillId());
        assertEquals("Spring Boot", r1.getNormalizedName());
        assertEquals("BACKEND", r1.getCategory());

        var r2 = service.normalize("vue-3");
        assertEquals(2L, r2.getSkillId());
        assertEquals("Vue 3", r2.getNormalizedName());
    }

    @Test
    @DisplayName("UT-SKILL-02: 长短语回退最长匹配（如 薪酬绩效体系 -> 薪酬绩效）")
    void shouldFallbackLongestSubstringMatch() {
        var r = service.normalize("薪酬绩效体系设计");
        assertEquals(3L, r.getSkillId());
        assertEquals("薪酬绩效", r.getNormalizedName());
        assertEquals("HR_ADMIN", r.getCategory());
    }

    @Test
    @DisplayName("UT-SKILL-03: 文本技能抽取不误伤单词子串")
    void shouldExtractSkillsFromTextAccurately() {
        var found = service.extractFromText("负责使用 SpringBoot + Vue3 搭建企业薪酬绩效管理系统");
        List<String> names = found.stream().map(SkillNormalizationService.NormalizedSkill::getNormalizedName).toList();
        assertTrue(names.contains("Spring Boot"));
        assertTrue(names.contains("Vue 3"));
        assertTrue(names.contains("薪酬绩效"));
    }
}
