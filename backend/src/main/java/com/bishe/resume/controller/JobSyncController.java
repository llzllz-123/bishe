package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.service.JobSyncService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/sync")
@RequiredArgsConstructor
public class JobSyncController {
    private final JobSyncService jobSyncService;

    @Data
    public static class ResumeSyncRequest {
        private Long resumeId;
    }

    @Data
    public static class ManualSyncRequest {
        private String keyword;
        private String categoryGroup;
        private List<String> sources;
        private Integer limitPerSource = 5;
    }

    /**
     * Student resume-driven live online job discovery & immediate recommendation pool update.
     */
    @PostMapping("/by-resume")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<Map<String, Object>> syncByResume(
            @RequestBody(required = false) ResumeSyncRequest req,
            @AuthenticationPrincipal CurrentUser user) {
        Long resumeId = req == null ? null : req.getResumeId();
        return ApiResponse.ok("已按简历意向完成联网岗位同步", jobSyncService.syncByResumeIntent(resumeId, user));
    }

    /**
     * Admin / HR one-click full-industry live online job sync.
     */
    @PostMapping("/manual")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Map<String, Object>> syncManual(@RequestBody(required = false) ManualSyncRequest req) {
        ManualSyncRequest r = req == null ? new ManualSyncRequest() : req;
        return ApiResponse.ok("全行业公开岗位联网同步完成", jobSyncService.syncManual(
                r.getKeyword(), r.getCategoryGroup(), r.getSources(), r.getLimitPerSource()));
    }

    @PostMapping("/reclean")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Map<String, Object>> reclean() {
        return ApiResponse.ok("已重新清洗联网同步岗位的行业分类、技能画像与向量", jobSyncService.recleanSyncedJobs());
    }

    @GetMapping("/logs")
    @PreAuthorize("hasAnyRole('ADMIN','HR')")
    public ApiResponse<Map<String, Object>> logs() {
        return ApiResponse.ok(jobSyncService.getSyncOverviewAndLogs());
    }
}
