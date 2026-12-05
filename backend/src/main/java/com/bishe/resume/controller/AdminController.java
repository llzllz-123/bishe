package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.entity.Job;
import com.bishe.resume.entity.ResumeParseTask;
import com.bishe.resume.entity.SysConfig;
import com.bishe.resume.entity.SysUser;
import com.bishe.resume.service.AdminAnalyticsService;
import com.bishe.resume.service.AdminService;
import com.bishe.resume.service.EvaluationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService adminService;
    private final AdminAnalyticsService adminAnalyticsService;
    private final EvaluationService evaluationService;

    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview() {
        return ApiResponse.ok(adminService.getOverview());
    }

    @GetMapping("/analytics")
    public ApiResponse<Map<String, Object>> analytics() {
        return ApiResponse.ok(adminAnalyticsService.getDashboardAnalytics());
    }

    @PostMapping("/eval/run")
    public ApiResponse<Map<String, Object>> runEval() {
        return ApiResponse.ok("算法对照实验运行完成", evaluationService.runControlledExperiment());
    }

    @GetMapping("/users")
    public ApiResponse<List<SysUser>> users() {
        return ApiResponse.ok(adminService.listUsers());
    }

    @PatchMapping("/users/{id}/status")
    public ApiResponse<Void> userStatus(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        adminService.updateUserStatus(id, body.get("status"));
        return ApiResponse.ok("用户状态已更新", null);
    }

    @GetMapping("/jobs")
    public ApiResponse<List<Job>> jobs(@RequestParam(required = false) String status) {
        return ApiResponse.ok(adminService.listAllJobs(status));
    }

    @PostMapping("/jobs/{id}/review")
    public ApiResponse<Void> reviewJob(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        boolean approved = Boolean.TRUE.equals(body.get("approved"));
        String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason"));
        adminService.reviewJob(id, approved, reason);
        return ApiResponse.ok(approved ? "审核通过并已发布" : "已驳回", null);
    }

    @GetMapping("/parse-tasks")
    public ApiResponse<List<ResumeParseTask>> parseTasks() {
        return ApiResponse.ok(adminService.listRecentTasks());
    }

    @GetMapping("/configs")
    public ApiResponse<List<SysConfig>> configs() {
        return ApiResponse.ok(adminService.listConfigs());
    }

    @PutMapping("/configs")
    public ApiResponse<Void> updateConfig(@RequestBody Map<String, String> body) {
        body.forEach(adminService::updateConfig);
        return ApiResponse.ok("配置已保存", null);
    }
}
