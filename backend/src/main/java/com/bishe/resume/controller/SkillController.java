package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.dto.SkillDictRequest;
import com.bishe.resume.entity.SkillDict;
import com.bishe.resume.service.SkillNormalizationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/skills")
@RequiredArgsConstructor
public class SkillController {
    private final SkillNormalizationService skillNormalizationService;

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category) {
        return ApiResponse.ok(skillNormalizationService.listAllWithAliases(keyword, category));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<SkillDict> create(@Valid @RequestBody SkillDictRequest req) {
        return ApiResponse.ok("新增技能成功", skillNormalizationService.createOrUpdate(null, req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<SkillDict> update(@PathVariable Long id, @Valid @RequestBody SkillDictRequest req) {
        return ApiResponse.ok("更新技能成功", skillNormalizationService.createOrUpdate(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        skillNormalizationService.deleteSkill(id);
        return ApiResponse.ok("删除成功", null);
    }
}
