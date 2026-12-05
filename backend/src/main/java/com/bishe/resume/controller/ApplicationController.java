package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.service.ApplicationService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/applications")
@RequiredArgsConstructor
public class ApplicationController {
    private final ApplicationService applicationService;

    @Data
    public static class ApplyRequest {
        private Long jobId;
        private Long resumeId;
    }

    @Data
    public static class ConfirmInterviewRequest {
        private String confirmStatus = "CONFIRMED";
        private String note = "";
    }

    @Data
    public static class HrStatusRequest {
        private String status;
        private String interviewTime;
        private String interviewLocation;
        private String interviewNote;
        private String hrRemark;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<Map<String, Object>> apply(
            @RequestBody ApplyRequest req,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("简历投递成功", applicationService.applyToJob(req.getJobId(), req.getResumeId(), user));
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<Map<String, Object>> mine(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(applicationService.listStudentApplicationsAndFavorites(user));
    }

    @PostMapping("/{id}/confirm-interview")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<Map<String, Object>> confirmInterview(
            @PathVariable Long id,
            @RequestBody ConfirmInterviewRequest req,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("面试确认状态已更新",
                applicationService.confirmInterview(id, req.getConfirmStatus(), req.getNote(), user));
    }

    @GetMapping("/hr")
    @PreAuthorize("hasAnyRole('HR','ADMIN')")
    public ApiResponse<Map<String, Object>> hrList(
            @RequestParam(required = false) Long jobId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "score") String sortBy,
            @AuthenticationPrincipal CurrentUser hr) {
        return ApiResponse.ok(applicationService.listHrApplications(jobId, status, sortBy, hr));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('HR','ADMIN')")
    public ApiResponse<Map<String, Object>> updateStatus(
            @PathVariable Long id,
            @RequestBody HrStatusRequest req,
            @AuthenticationPrincipal CurrentUser hr) {
        return ApiResponse.ok("投递进度已更新", applicationService.updateApplicationStatus(
                id, req.getStatus(), req.getInterviewTime(),
                req.getInterviewLocation(), req.getInterviewNote(), req.getHrRemark(), hr));
    }
}
