package com.bishe.resume.controller;

import com.bishe.resume.common.ApiResponse;
import com.bishe.resume.service.JobCategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
public class CategoryController {
    private final JobCategoryService jobCategoryService;

    @GetMapping("/tree")
    public ApiResponse<Map<String, Object>> tree() {
        return ApiResponse.ok(jobCategoryService.getCategoryTreeWithCounts());
    }
}
