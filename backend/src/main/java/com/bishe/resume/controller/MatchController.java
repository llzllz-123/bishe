package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.MatchExplainRequest;
import com.bishe.resume.dto.MatchItemVO;
import com.bishe.resume.dto.RecommendationResponseVO;
import com.bishe.resume.service.MatchEngineService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/match")
@RequiredArgsConstructor
public class MatchController {
    private final MatchEngineService matchEngineService;

    @GetMapping("/recommendations")
    @PreAuthorize("hasAnyRole('STUDENT','ADMIN')")
    public ApiResponse<RecommendationResponseVO> recommendations(
            @RequestParam(required = false) Long resumeId,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) String categoryGroup,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "false") boolean onlyQualified,
            @RequestParam(defaultValue = "12") int topN,
            @RequestParam(defaultValue = "false") boolean forceRefresh,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(matchEngineService.recommendJobsForStudent(
                resumeId, city, jobType, categoryGroup, category, onlyQualified, topN, forceRefresh, user));
    }

    @GetMapping("/pair")
    public ApiResponse<MatchItemVO> evaluatePair(
            @RequestParam Long resumeId,
            @RequestParam Long jobId,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(matchEngineService.evaluateSinglePair(resumeId, jobId, user));
    }

    @PostMapping("/explain")
    public ApiResponse<MatchItemVO> explain(
            @Valid @RequestBody MatchExplainRequest req,
            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(matchEngineService.explainMatch(
                req.getResumeId(), req.getJobId(), req.isForceRefresh(), user));
    }

    @GetMapping("/weights")
    public ApiResponse<Map<String, Double>> weights() {
        return ApiResponse.ok(matchEngineService.loadNormalizedWeights().toMap());
    }
}
