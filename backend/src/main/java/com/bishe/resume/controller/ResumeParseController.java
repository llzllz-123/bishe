package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.ParsedResumeDraft;
import com.bishe.resume.dto.TalentProfileVO;
import com.bishe.resume.service.ResumeParseService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/resume-tasks")
@PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
@RequiredArgsConstructor
public class ResumeParseController {
    private final ResumeParseService resumeParseService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Map<String, Object>> upload(
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("上传成功，正在异步解析简历", resumeParseService.uploadAndCreateTask(file, user));
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> myTasks(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(resumeParseService.listMyTasks(user));
    }

    @GetMapping("/{taskId}")
    public ApiResponse<Map<String, Object>> detail(
            @PathVariable Long taskId,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(resumeParseService.getTaskDetail(taskId, user));
    }

    @PostMapping("/{taskId}/retry")
    public ApiResponse<Map<String, Object>> retry(
            @PathVariable Long taskId,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("已重新发起解析任务", resumeParseService.retryTask(taskId, user));
    }

    @PostMapping("/{taskId}/confirm")
    public ApiResponse<TalentProfileVO> confirm(
            @PathVariable Long taskId,
            @RequestBody ParsedResumeDraft confirmedDraft,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("简历已确认入库并生成人才画像", resumeParseService.confirmTask(taskId, confirmedDraft, user));
    }

    @DeleteMapping("/{taskId}")
    public ApiResponse<Void> deleteTask(
            @PathVariable Long taskId,
            @AuthenticationPrincipal CurrentUser user) {
        resumeParseService.deleteTask(taskId, user);
        return ApiResponse.ok("解析任务已删除", null);
    }

    @GetMapping("/{taskId}/file")
    public ResponseEntity<Resource> previewFile(
            @PathVariable Long taskId,
            @AuthenticationPrincipal CurrentUser user) {
        var preview = resumeParseService.loadFileForPreview(taskId, user);
        String encoded = URLEncoder.encode(preview.originalFilename(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(preview.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''" + encoded)
                .body(preview.resource());
    }
}
