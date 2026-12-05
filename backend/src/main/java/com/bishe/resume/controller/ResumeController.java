package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.ParsedResumeDraft;
import com.bishe.resume.dto.TalentProfileVO;
import com.bishe.resume.entity.Resume;
import com.bishe.resume.service.TalentProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/resumes")
@RequiredArgsConstructor
public class ResumeController {
    private final TalentProfileService talentProfileService;

    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<List<Resume>> mine(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(talentProfileService.listMyResumes(user.getUserId()));
    }

    @GetMapping("/{id}/profile")
    public ApiResponse<TalentProfileVO> profile(
            @PathVariable Long id,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(talentProfileService.getProfile(id, user));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<TalentProfileVO> create(
            @RequestBody ParsedResumeDraft draft,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("简历创建成功", talentProfileService.saveOrUpdateResumeFromDraft(
                null, user.getUserId(), null, "", "", "", "MANUAL", draft));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<TalentProfileVO> update(
            @PathVariable Long id,
            @RequestBody ParsedResumeDraft draft,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("简历与人才画像已更新", talentProfileService.saveOrUpdateResumeFromDraft(
                id, user.getUserId(), null, null, null, null, null, draft));
    }

    @PostMapping("/{id}/rebuild-profile")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<TalentProfileVO> rebuild(
            @PathVariable Long id,
            @AuthenticationPrincipal CurrentUser user) {
        talentProfileService.assertOwnerOrAdmin(id, user);
        return ApiResponse.ok("人才画像与语义向量已刷新", talentProfileService.rebuildProfileEmbeddingAndCache(id));
    }

    @PatchMapping("/{id}/default")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<Void> setDefault(@PathVariable Long id, @AuthenticationPrincipal CurrentUser user) {
        talentProfileService.setDefaultResume(id, user);
        return ApiResponse.ok("已设为默认简历", null);
    }

    @PatchMapping("/{id}/public")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<Void> setPublic(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> body,
            @AuthenticationPrincipal CurrentUser user) {
        talentProfileService.updatePublicStatus(id, Boolean.TRUE.equals(body.get("isPublic")), user);
        return ApiResponse.ok("公开状态已更新", null);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<Void> delete(@PathVariable Long id, @AuthenticationPrincipal CurrentUser user) {
        talentProfileService.deleteResume(id, user);
        return ApiResponse.ok("简历已删除", null);
    }
}
