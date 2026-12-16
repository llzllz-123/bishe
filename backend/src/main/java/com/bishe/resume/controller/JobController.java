package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.JdParseRequest;
import com.bishe.resume.dto.JdParseResponseVO;
import com.bishe.resume.dto.JobDetailVO;
import com.bishe.resume.dto.JobSaveRequest;
import com.bishe.resume.service.JobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
public class JobController {
    private final JobService jobService;

    @GetMapping
    public ApiResponse<Map<String, Object>> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String categoryGroup,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) String sourcePlatform,
            @RequestParam(required = false) Integer degreeLevel,
            @RequestParam(required = false) Integer salaryMin,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "12") Integer size,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(jobService.searchJobs(
                keyword, city, categoryGroup, category, jobType, sourcePlatform, degreeLevel, salaryMin, page, size, user));
    }

    @GetMapping("/{id}")
    public ApiResponse<JobDetailVO> detail(@PathVariable Long id, @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(jobService.getDetail(id, user));
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('HR','ADMIN')")
    public ApiResponse<List<JobDetailVO>> myJobs(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(jobService.listMyHrJobs(user));
    }

    @PostMapping("/parse-jd")
    @PreAuthorize("hasAnyRole('HR','ADMIN')")
    public ApiResponse<JdParseResponseVO> parseJd(@Valid @RequestBody JdParseRequest req) {
        return ApiResponse.ok("JD 智能解析完成", jobService.parseJd(req.getRawText()));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('HR','ADMIN')")
    public ApiResponse<JobDetailVO> create(@Valid @RequestBody JobSaveRequest req, @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("岗位发布成功", jobService.saveJob(null, req, user));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('HR','ADMIN')")
    public ApiResponse<JobDetailVO> update(@PathVariable Long id, @Valid @RequestBody JobSaveRequest req, @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("岗位更新成功", jobService.saveJob(id, req, user));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('HR','ADMIN')")
    public ApiResponse<Void> status(@PathVariable Long id, @RequestBody Map<String, String> body, @AuthenticationPrincipal CurrentUser user) {
        jobService.updateJobStatus(id, body.getOrDefault("status", "OFFLINE"), user);
        return ApiResponse.ok("状态已更新", null);
    }

    @PostMapping("/{id}/behavior")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<Map<String, Object>> behavior(
            @PathVariable Long id,
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal CurrentUser user) {
        String action = body.getOrDefault("action", "FAVORITE");
        boolean active = jobService.toggleBehavior(user.getUserId(), id, action);
        return ApiResponse.ok(Map.of("action", action, "active", active));
    }

    @GetMapping("/disliked")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<List<JobDetailVO>> disliked(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(jobService.listDislikedJobs(user));
    }
}
