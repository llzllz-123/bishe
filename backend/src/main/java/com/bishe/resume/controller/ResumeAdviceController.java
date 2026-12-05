package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.ResumeAdviceRequest;
import com.bishe.resume.dto.ResumeAdviceVO;
import com.bishe.resume.service.ResumeAdviceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/advice")
@RequiredArgsConstructor
public class ResumeAdviceController {
    private final ResumeAdviceService resumeAdviceService;

    @PostMapping("/generate")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<ResumeAdviceVO> generate(
            @Valid @RequestBody ResumeAdviceRequest req,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok("简历完善建议生成成功", resumeAdviceService.generateAdvice(
                req.getResumeId(), req.getJobId(), req.isForceRefresh(), user));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<List<ResumeAdviceVO>> history(
            @RequestParam(required = false) Long resumeId,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(resumeAdviceService.listHistory(resumeId, user));
    }
}
