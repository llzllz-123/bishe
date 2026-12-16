package com.bishe.resume.service;

import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.dto.ParsedResumeDraft;
import com.bishe.resume.entity.ResumeParseTask;
import com.bishe.resume.mapper.ResumeParseTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Dedicated async bean so Spring @Async proxy intercepts task execution reliably.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResumeParseAsyncWorker {
    private final ResumeParseTaskMapper taskMapper;
    private final DocumentTextExtractor documentTextExtractor;
    private final ResumeDesensitizer resumeDesensitizer;
    private final AiGatewayService aiGatewayService;

    @Async("resumeParseExecutor")
    public void processTaskAsync(Long taskId) {
        long start = System.currentTimeMillis();
        ResumeParseTask task = taskMapper.selectById(taskId);
        if (task == null) return;

        List<String> warnings = new ArrayList<>();
        try {
            // Stage 1: Text extraction (PDFBox / POI / OCR)
            updateProgress(task, "EXTRACTING", 20, null);
            File file = new File(task.getStoredPath());
            if (!file.exists()) {
                throw new IllegalStateException("原始简历文件不存在");
            }

            if ("IMAGE".equals(task.getFileType())) {
                updateProgress(task, "OCR_RUNNING", 35, null);
            }
            var extract = documentTextExtractor.extract(file, task.getFileType());
            warnings.addAll(extract.getWarnings());
            task.setUsedOcr(extract.isUsedOcr() ? 1 : 0);
            task.setOcrConfidence(extract.getOcrConfidence());
            task.setRawText(extract.getText());

            // Stage 2: Local Privacy Desensitization
            var des = resumeDesensitizer.desensitize(extract.getText());
            task.setDesensitizedText(des.getDesensitizedText());
            task.setDesensitizeMapJson(JsonUtil.toJson(des.getPlaceholderMap()));
            updateProgress(task, "AI_PARSING", 60, null);

            // Stage 3: Spring AI DeepSeek Structured Extraction (+ automatic fallback)
            var aiRes = aiGatewayService.extractResume(des.getDesensitizedText());
            warnings.addAll(aiRes.getWarnings());
            ParsedResumeDraft draft = aiRes.getDraft();

            // Stage 4: Restore locally extracted sensitive fields (phone/email/wechat/qq) into draft
            if (draft != null) {
                draft.setPhone(resumeDesensitizer.restoreValue(draft.getPhone(), des.getPlaceholderMap(), des.getPrimaryPhone()));
                draft.setEmail(resumeDesensitizer.restoreValue(draft.getEmail(), des.getPlaceholderMap(), des.getPrimaryEmail()));
                if (draft.getSelfSummary() != null && !draft.getSelfSummary().isBlank()) {
                    draft.setSelfSummary(resumeDesensitizer.restoreText(draft.getSelfSummary(), des.getPlaceholderMap()));
                }
                if (draft.getTitle() == null || draft.getTitle().isBlank()) {
                    String baseName = task.getOriginalFilename().replaceFirst("\\.[^.]+$", "");
                    draft.setTitle(baseName);
                }
            }

            task.setExtractedJson(JsonUtil.toJson(draft));
            task.setWarningsJson(JsonUtil.toJson(warnings));
            task.setModelUsed(aiRes.getModelUsed());
            task.setDurationMs(System.currentTimeMillis() - start);
            task.setErrorMessage("");
            updateProgress(task, "WAITING_CONFIRM", 100, null);

            log.info("Resume parse task {} completed in {}ms (ocr={}, model={})",
                    taskId, task.getDurationMs(), task.getUsedOcr(), task.getModelUsed());
        } catch (Exception e) {
            log.error("Resume parse task {} failed: {}", taskId, e.getMessage(), e);
            task.setDurationMs(System.currentTimeMillis() - start);
            task.setWarningsJson(JsonUtil.toJson(warnings));
            updateProgress(task, "FAILED", 100, e.getMessage() == null ? "简历解析失败" : e.getMessage());
        }
    }

    private void updateProgress(ResumeParseTask task, String status, int progress, String error) {
        task.setStatus(status);
        task.setProgress(progress);
        if (error != null) {
            task.setErrorMessage(error.length() > 480 ? error.substring(0, 480) : error);
        }
        taskMapper.updateById(task);
    }
}
