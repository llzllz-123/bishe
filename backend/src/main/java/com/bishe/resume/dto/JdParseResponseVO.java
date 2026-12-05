package com.bishe.resume.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class JdParseResponseVO {
    private JobSaveRequest draft;
    private String modelUsed;
    private boolean degraded;
    private List<String> semanticTags = new ArrayList<>();
    private List<String> warnings = new ArrayList<>();
}
