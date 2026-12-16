package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.service.HrCandidateService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/hr")
@PreAuthorize("hasAnyRole('HR','ADMIN')")
@RequiredArgsConstructor
public class HrCandidateController {
    private final HrCandidateService hrCandidateService;

    @GetMapping("/jobs/{jobId}/candidates")
    public ApiResponse<Map<String, Object>> rankCandidatesForJob(
            @PathVariable Long jobId,
            @RequestParam(defaultValue = "false") boolean onlyQualified,
            @RequestParam(required = false) Double minScore,
            @RequestParam(defaultValue = "20") int topN,
            @AuthenticationPrincipal CurrentUser hr) {
        return ApiResponse.ok(hrCandidateService.rankCandidatesForJob(jobId, onlyQualified, minScore, topN, hr));
    }

    @GetMapping("/candidates/search")
    public ApiResponse<Map<String, Object>> searchTalentPool(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String skills,
            @RequestParam(defaultValue = "ANY") String skillMatchMode,
            @RequestParam(required = false) Integer minDegreeLevel,
            @RequestParam(required = false) Double minExpYears,
            @RequestParam(required = false) Double maxExpYears,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Integer maxSalary,
            @RequestParam(required = false) String jobType,
            @RequestParam(defaultValue = "relevance") String sortBy,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "50") Integer size) {
        List<String> skillList = (skills == null || skills.isBlank())
                ? Collections.emptyList()
                : Arrays.stream(skills.split("[,，、]"))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();
        return ApiResponse.ok(hrCandidateService.searchTalentPool(
                keyword, skillList, skillMatchMode, minDegreeLevel,
                minExpYears, maxExpYears, city, maxSalary, jobType, sortBy, page, size));
    }
}
