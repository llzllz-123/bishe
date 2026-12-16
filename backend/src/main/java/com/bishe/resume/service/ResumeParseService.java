package com.bishe.resume.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bishe.resume.common.BusinessException;
import com.bishe.resume.common.JsonUtil;
import com.bishe.resume.config.CurrentUser;
import com.bishe.resume.dto.ParsedResumeDraft;
import com.bishe.resume.dto.TalentProfileVO;
import com.bishe.resume.entity.ResumeParseTask;
import com.bishe.resume.mapper.ResumeParseTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ResumeParseService {
    private final ResumeParseTaskMapper taskMapper;
    private final DocumentTextExtractor documentTextExtractor;
    private final ResumeParseAsyncWorker asyncWorker;
    private final TalentProfileService talentProfileService;

    @Value("${app.storage.upload-dir:./uploads}")
    private String uploadDir;

    public Map<String, Object> uploadAndCreateTask(MultipartFile file, CurrentUser user) {
        String fileType = documentTextExtractor.detectAndValidateFileType(file);
        String original = sanitizeFilename(file.getOriginalFilename());
        String ext = original.substring(original.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        String safeFileName = UUID.randomUUID().toString().replace("-", "") + ext;

        Path dir = Paths.get(uploadDir, "resumes", String.valueOf(user.getUserId()));
        Path target = dir.resolve(safeFileName).normalize();
        if (!target.startsWith(dir.normalize())) {
            throw new BusinessException(400, "非法文件路径");
        }
        try {
            Files.createDirectories(dir);
            file.transferTo(target.toFile());
        } catch (IOException e) {
            throw new BusinessException(500, "文件保存失败: " + e.getMessage());
        }

        ResumeParseTask task = new ResumeParseTask();
        task.setUserId(user.getUserId());
        task.setOriginalFilename(original);
        task.setStoredPath(target.toAbsolutePath().toString());
        task.setFileType(fileType);
        task.setFileSize(file.getSize());
        task.setStatus("UPLOADED");
        task.setProgress(10);
        task.setUsedOcr(0);
        task.setRetryCount(0);
        taskMapper.insert(task);

        // Kick off asynchronous extraction + desensitization + AI parsing
        asyncWorker.processTaskAsync(task.getId());

        return toTaskView(task);
    }

    public List<Map<String, Object>> listMyTasks(CurrentUser user) {
        boolean isAdmin = "ADMIN".equals(user.getRole());
        LambdaQueryWrapper<ResumeParseTask> qw = new LambdaQueryWrapper<ResumeParseTask>()
                .orderByDesc(ResumeParseTask::getCreatedAt)
                .last("LIMIT 20");
        if (!isAdmin) {
            qw.eq(ResumeParseTask::getUserId, user.getUserId());
        }
        List<ResumeParseTask> list = taskMapper.selectList(qw);
        return list.stream()
                .filter(t -> isAdmin || Objects.equals(t.getUserId(), user.getUserId()))
                .map(this::toTaskView)
                .toList();
    }

    public Map<String, Object> getTaskDetail(Long taskId, CurrentUser user) {
        ResumeParseTask task = loadOwnedTask(taskId, user);
        return toTaskView(task);
    }

    private static final Set<String> IN_PROGRESS_STATUSES = Set.of("UPLOADED", "EXTRACTING", "OCR_RUNNING", "AI_PARSING");
    private static final int MAX_RETRY_COUNT = 5;

    public Map<String, Object> retryTask(Long taskId, CurrentUser user) {
        ResumeParseTask task = loadOwnedTask(taskId, user);
        if (IN_PROGRESS_STATUSES.contains(task.getStatus())) {
            throw new BusinessException(400, "任务正在解析中，请稍候查看进度");
        }
        int currentRetry = task.getRetryCount() == null ? 0 : task.getRetryCount();
        if (currentRetry >= MAX_RETRY_COUNT) {
            throw new BusinessException(400, "重试次数已达上限（" + MAX_RETRY_COUNT + "次），请重新上传简历文件");
        }
        task.setRetryCount(currentRetry + 1);
        task.setStatus("UPLOADED");
        task.setProgress(10);
        task.setErrorMessage("");
        taskMapper.updateById(task);
        asyncWorker.processTaskAsync(task.getId());
        return toTaskView(task);
    }

    public TalentProfileVO confirmTask(Long taskId, ParsedResumeDraft confirmedDraft, CurrentUser user) {
        ResumeParseTask task = loadOwnedTask(taskId, user);
        TalentProfileVO vo = talentProfileService.saveOrUpdateResumeFromDraft(
                task.getResumeId(),
                task.getUserId(),
                task.getId(),
                task.getStoredPath(),
                task.getOriginalFilename(),
                task.getFileType(),
                task.getModelUsed(),
                confirmedDraft
        );
        task.setResumeId(vo.getResume().getId());
        task.setStatus("COMPLETED");
        task.setProgress(100);
        taskMapper.updateById(task);
        return vo;
    }

    public void deleteTask(Long taskId, CurrentUser user) {
        ResumeParseTask task = loadOwnedTask(taskId, user);
        String storedPath = task.getStoredPath();
        boolean hasLinkedResume = task.getResumeId() != null;
        taskMapper.deleteById(task.getId());
        // Clean up orphan file on disk safely within uploadDir
        if (!hasLinkedResume && storedPath != null && !storedPath.isBlank()) {
            try {
                Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
                Path target = Paths.get(storedPath).toAbsolutePath().normalize();
                if (target.startsWith(root)) {
                    Files.deleteIfExists(target);
                }
            } catch (Exception e) {
                log.warn("Failed to remove uploaded file for task {}: {}", taskId, e.getMessage());
            }
        }
    }

    public FilePreview loadFileForPreview(Long taskId, CurrentUser user) {
        ResumeParseTask task = loadOwnedTask(taskId, user);
        File file = new File(task.getStoredPath());
        if (!file.exists()) {
            throw new BusinessException(404, "原始简历文件不存在");
        }
        String contentType = switch (task.getFileType()) {
            case "PDF" -> "application/pdf";
            case "DOCX" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            default -> {
                String lower = task.getOriginalFilename().toLowerCase(Locale.ROOT);
                if (lower.endsWith(".png")) yield "image/png";
                if (lower.endsWith(".webp")) yield "image/webp";
                yield "image/jpeg";
            }
        };
        return new FilePreview(new FileSystemResource(file), contentType, task.getOriginalFilename());
    }

    public record FilePreview(Resource resource, String contentType, String originalFilename) {}

    private ResumeParseTask loadOwnedTask(Long taskId, CurrentUser user) {
        ResumeParseTask task = taskMapper.selectById(taskId);
        if (task == null) throw new BusinessException(404, "解析任务不存在");
        if (!"ADMIN".equals(user.getRole()) && !Objects.equals(task.getUserId(), user.getUserId())) {
            throw new BusinessException(403, "无权访问他人的解析任务");
        }
        return task;
    }

    private Map<String, Object> toTaskView(ResumeParseTask t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("resumeId", t.getResumeId());
        m.put("originalFilename", t.getOriginalFilename());
        m.put("fileType", t.getFileType());
        m.put("fileSize", t.getFileSize());
        m.put("status", t.getStatus());
        m.put("progress", t.getProgress());
        m.put("usedOcr", t.getUsedOcr() != null && t.getUsedOcr() == 1);
        m.put("ocrConfidence", t.getOcrConfidence());
        m.put("desensitizedText", t.getDesensitizedText());
        m.put("extractedDraft", JsonUtil.fromJson(t.getExtractedJson(), ParsedResumeDraft.class));
        m.put("warnings", JsonUtil.parseStringList(t.getWarningsJson()));
        m.put("errorMessage", t.getErrorMessage());
        m.put("modelUsed", t.getModelUsed());
        m.put("durationMs", t.getDurationMs());
        m.put("retryCount", t.getRetryCount());
        m.put("createdAt", t.getCreatedAt());
        return m;
    }

    private String sanitizeFilename(String name) {
        if (name == null) return "resume.pdf";
        return Paths.get(name).getFileName().toString().replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
