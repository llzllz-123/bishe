package com.bishe.resume.service;

import com.bishe.resume.common.BusinessException;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Slf4j
@Component
public class DocumentTextExtractor {

    @Value("${app.ocr.tesseract-cmd:C:/Program Files/Tesseract-OCR/tesseract.exe}")
    private String tesseractCmd;

    @Value("${app.ocr.tessdata-path:C:/Program Files/Tesseract-OCR/tessdata}")
    private String tessdataPath;

    @Value("${app.ocr.languages:chi_sim+eng}")
    private String ocrLanguages;

    @Data
    public static class ExtractResult {
        private String text;
        private boolean usedOcr;
        private BigDecimal ocrConfidence;
        private List<String> warnings = new ArrayList<>();
    }

    /**
     * Validates extension and magic bytes to prevent spoofed file uploads.
     * Returns canonical fileType: PDF / DOCX / IMAGE.
     */
    public String detectAndValidateFileType(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "上传文件不能为空");
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.contains(".")) {
            throw new BusinessException(400, "文件名缺少有效扩展名");
        }
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        byte[] header = new byte[12];
        int read;
        try (InputStream is = file.getInputStream()) {
            read = is.read(header);
        } catch (IOException e) {
            throw new BusinessException(400, "读取上传文件失败");
        }
        if (read < 4) {
            throw new BusinessException(400, "文件内容过短或已损坏");
        }

        if ("pdf".equals(ext)) {
            if (header[0] == '%' && header[1] == 'P' && header[2] == 'D' && header[3] == 'F') {
                return "PDF";
            }
            throw new BusinessException(400, "文件扩展名为 PDF 但文件头校验不通过");
        }
        if ("docx".equals(ext)) {
            if (header[0] == 'P' && header[1] == 'K' && header[2] == 0x03 && header[3] == 0x04) {
                return "DOCX";
            }
            throw new BusinessException(400, "文件扩展名为 DOCX 但文件头校验不通过");
        }
        if (List.of("png", "jpg", "jpeg", "bmp", "webp").contains(ext)) {
            boolean isPng = (header[0] & 0xFF) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G';
            boolean isJpg = (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
            boolean isBmp = header[0] == 'B' && header[1] == 'M';
            boolean isWebp = header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F';
            if (isPng || isJpg || isBmp || isWebp) {
                return "IMAGE";
            }
            throw new BusinessException(400, "图片文件头校验不通过，请上传真实 PNG/JPG/BMP/WebP 图片");
        }
        throw new BusinessException(400, "仅支持 PDF、DOCX、PNG、JPG、JPEG、BMP、WebP 格式简历");
    }

    public ExtractResult extract(File file, String fileType) throws Exception {
        return switch (fileType) {
            case "PDF" -> extractPdf(file);
            case "DOCX" -> extractDocx(file);
            case "IMAGE" -> extractImage(file);
            default -> throw new BusinessException(400, "不支持的文件类型: " + fileType);
        };
    }

    private ExtractResult extractPdf(File file) throws Exception {
        ExtractResult result = new ExtractResult();
        try (PDDocument doc = Loader.loadPDF(file)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = cleanText(stripper.getText(doc));

            if (isEffectiveResumeText(text)) {
                result.setText(text);
                result.setUsedOcr(false);
                return result;
            }

            // Fallback to OCR for scanned/image-based PDFs
            log.info("PDF text insufficient (len={}), triggering Tesseract OCR fallback", text.length());
            result.setUsedOcr(true);
            result.getWarnings().add("检测到该 PDF 为扫描件或图片型简历，已自动触发 Tesseract OCR 识别，请仔细核对文字。");

            PDFRenderer renderer = new PDFRenderer(doc);
            int maxPages = Math.min(doc.getNumberOfPages(), 5);
            StringBuilder ocrText = new StringBuilder();
            double confSum = 0;
            int confPages = 0;

            for (int i = 0; i < maxPages; i++) {
                BufferedImage pageImg = renderer.renderImageWithDPI(i, 200, ImageType.GRAY);
                OcrOutput pageOcr = runTesseractOcr(pageImg);
                if (!pageOcr.text.isBlank()) {
                    ocrText.append(pageOcr.text).append("\n");
                }
                if (pageOcr.confidence > 0) {
                    confSum += pageOcr.confidence;
                    confPages++;
                }
            }
            String merged = cleanText(ocrText.toString());
            result.setText(merged.isBlank() ? text : merged);
            if (confPages > 0) {
                BigDecimal avgConf = BigDecimal.valueOf(confSum / confPages).setScale(2, RoundingMode.HALF_UP);
                result.setOcrConfidence(avgConf);
                if (avgConf.doubleValue() < 70.0) {
                    result.getWarnings().add("OCR 识别置信度偏低（" + avgConf + "%），建议核对姓名、联系方式与时间段。");
                }
            }
            return result;
        }
    }

    private ExtractResult extractDocx(File file) throws Exception {
        ExtractResult result = new ExtractResult();
        StringBuilder sb = new StringBuilder();
        try (FileInputStream fis = new FileInputStream(file);
             XWPFDocument doc = new XWPFDocument(fis)) {
            for (IBodyElement elem : doc.getBodyElements()) {
                if (elem instanceof XWPFParagraph p) {
                    String t = p.getText();
                    if (t != null && !t.isBlank()) {
                        sb.append(t.trim()).append("\n");
                    }
                } else if (elem instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        List<String> cells = new ArrayList<>();
                        for (XWPFTableCell cell : row.getTableCells()) {
                            String ct = cell.getText();
                            if (ct != null && !ct.isBlank()) {
                                cells.add(ct.trim().replaceAll("\\s+", " "));
                            }
                        }
                        if (!cells.isEmpty()) {
                            sb.append(String.join(" | ", cells)).append("\n");
                        }
                    }
                }
            }
        }
        String text = cleanText(sb.toString());
        if (text.length() < 20) {
            result.getWarnings().add("DOCX 文档提取文本较少，可能包含嵌入图片，建议补充核对。");
        }
        result.setText(text);
        result.setUsedOcr(false);
        return result;
    }

    private ExtractResult extractImage(File file) throws Exception {
        ExtractResult result = new ExtractResult();
        BufferedImage img = ImageIO.read(file);
        if (img == null) {
            throw new BusinessException(400, "无法读取图片内容，请确认图片未损坏");
        }
        BufferedImage prepared = preprocessForOcr(img);
        OcrOutput ocr = runTesseractOcr(prepared);
        result.setText(cleanText(ocr.text));
        result.setUsedOcr(true);
        BigDecimal conf = BigDecimal.valueOf(ocr.confidence).setScale(2, RoundingMode.HALF_UP);
        result.setOcrConfidence(conf);
        result.getWarnings().add("图片简历已通过 Tesseract OCR（chi_sim+eng）识别，置信度 " + conf + "%。");
        if (ocr.confidence < 70.0) {
            result.getWarnings().add("图片清晰度偏低，请重点核对抽取后的字段。");
        }
        return result;
    }

    private BufferedImage preprocessForOcr(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        // Upscale small images to improve Chinese OCR recognition
        if (w < 1400) {
            double scale = Math.min(2.0, 1600.0 / Math.max(1, w));
            w = (int) (w * scale);
            h = (int) (h * scale);
        }
        BufferedImage gray = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = gray.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return gray;
    }

    private static class OcrOutput {
        String text = "";
        double confidence = 0.0;
    }

    private OcrOutput runTesseractOcr(BufferedImage image) throws Exception {
        Path tempImg = Files.createTempFile("resume_ocr_", ".png");
        try {
            ImageIO.write(image, "png", tempImg.toFile());
            List<String> cmd = List.of(
                    tesseractCmd,
                    tempImg.toAbsolutePath().toString(),
                    "stdout",
                    "--tessdata-dir", tessdataPath,
                    "-l", ocrLanguages,
                    "--psm", "6",
                    "tsv"
            );
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.environment().put("TESSDATA_PREFIX", tessdataPath);
            pb.redirectErrorStream(false);
            Process proc = pb.start();

            String tsv;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder out = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    out.append(line).append("\n");
                }
                tsv = out.toString();
            }
            int code = proc.waitFor();
            if (code != 0) {
                log.warn("Tesseract exited with code {}", code);
            }
            return parseTsvOutput(tsv);
        } finally {
            Files.deleteIfExists(tempImg);
        }
    }

    private OcrOutput parseTsvOutput(String tsv) {
        OcrOutput out = new OcrOutput();
        if (tsv == null || tsv.isBlank()) return out;
        StringBuilder text = new StringBuilder();
        double confSum = 0;
        int confCount = 0;
        String lastLineKey = "";

        String[] rows = tsv.split("\\r?\\n");
        for (int i = 1; i < rows.length; i++) {
            String[] cols = rows[i].split("\t", -1);
            if (cols.length < 12) continue;
            String word = cols[11].trim();
            if (word.isEmpty()) continue;
            String lineKey = cols[1] + "-" + cols[2] + "-" + cols[3] + "-" + cols[4];
            if (!lastLineKey.isEmpty() && !lineKey.equals(lastLineKey)) {
                text.append("\n");
            } else if (!text.isEmpty() && !text.substring(text.length() - 1).equals("\n")) {
                text.append(" ");
            }
            text.append(word);
            lastLineKey = lineKey;

            try {
                double c = Double.parseDouble(cols[10]);
                if (c >= 0) {
                    confSum += c;
                    confCount++;
                }
            } catch (NumberFormatException ignored) {}
        }
        out.text = text.toString();
        out.confidence = confCount > 0 ? confSum / confCount : 0.0;
        return out;
    }

    private boolean isEffectiveResumeText(String text) {
        if (text == null) return false;
        String compact = text.replaceAll("\\s+", "");
        if (compact.length() < 60) return false;
        long validChars = compact.chars()
                .filter(ch -> Character.isLetterOrDigit(ch)
                        || (ch >= 0x4E00 && ch <= 0x9FFF)
                        || ",.;:!?()[]/+-@#%&，。；：！？（）【】、".indexOf(ch) >= 0)
                .count();
        return ((double) validChars / compact.length()) >= 0.70;
    }

    private String cleanText(String raw) {
        if (raw == null) return "";
        return raw.replace("\r\n", "\n")
                .replace("\r", "\n")
                .replaceAll("[ \\t]{2,}", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }
}
