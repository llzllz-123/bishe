package com.bishe.resume.service;

import com.bishe.resume.common.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("UT-DOC: 文件魔数校验与上传安全单元测试")
class DocumentTextExtractorTest {

    private final DocumentTextExtractor extractor = new DocumentTextExtractor();

    @Test
    @DisplayName("UT-DOC-01: 合法 PDF / DOCX / PNG / JPG 文件头校验通过")
    void shouldAcceptValidMagicHeaders() {
        MockMultipartFile pdf = new MockMultipartFile("file", "resume.pdf", "application/pdf",
                "%PDF-1.7\n%mock".getBytes(StandardCharsets.US_ASCII));
        assertEquals("PDF", extractor.detectAndValidateFileType(pdf));

        MockMultipartFile docx = new MockMultipartFile("file", "resume.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                new byte[]{'P', 'K', 0x03, 0x04, 0x14, 0x00});
        assertEquals("DOCX", extractor.detectAndValidateFileType(docx));

        MockMultipartFile png = new MockMultipartFile("file", "resume.png", "image/png",
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        assertEquals("IMAGE", extractor.detectAndValidateFileType(png));

        MockMultipartFile jpg = new MockMultipartFile("file", "resume.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10});
        assertEquals("IMAGE", extractor.detectAndValidateFileType(jpg));
    }

    @Test
    @DisplayName("UT-DOC-02: 改后缀假 PDF / 假 DOCX / 空文件均被拦截")
    void shouldRejectSpoofedAndEmptyFiles() {
        MockMultipartFile fakePdf = new MockMultipartFile("file", "fake.pdf", "application/pdf",
                "MZ\u0090\u0000This is an exe disguised as pdf".getBytes(StandardCharsets.US_ASCII));
        assertThrows(BusinessException.class, () -> extractor.detectAndValidateFileType(fakePdf));

        MockMultipartFile fakeDocx = new MockMultipartFile("file", "fake.docx", "application/octet-stream",
                "plain text not zip".getBytes(StandardCharsets.UTF_8));
        assertThrows(BusinessException.class, () -> extractor.detectAndValidateFileType(fakeDocx));

        MockMultipartFile empty = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        assertThrows(BusinessException.class, () -> extractor.detectAndValidateFileType(empty));
    }

    @Test
    @DisplayName("UT-DOC-03: 不支持格式 (.exe/.zip/.sh) 与无扩展名文件被拦截")
    void shouldRejectUnsupportedExtensions() {
        MockMultipartFile exe = new MockMultipartFile("file", "malware.exe", "application/octet-stream",
                new byte[]{'M', 'Z', 0x50, 0x00, 0x02, 0x00});
        assertThrows(BusinessException.class, () -> extractor.detectAndValidateFileType(exe));

        MockMultipartFile zip = new MockMultipartFile("file", "archive.zip", "application/zip",
                new byte[]{'P', 'K', 0x03, 0x04, 0x14, 0x00});
        assertThrows(BusinessException.class, () -> extractor.detectAndValidateFileType(zip));

        MockMultipartFile noExt = new MockMultipartFile("file", "resume_no_ext", "application/pdf",
                "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII));
        assertThrows(BusinessException.class, () -> extractor.detectAndValidateFileType(noExt));

        MockMultipartFile webp = new MockMultipartFile("file", "resume.webp", "image/webp",
                new byte[]{'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P'});
        BusinessException webpEx = assertThrows(BusinessException.class, () -> extractor.detectAndValidateFileType(webp));
        assertTrue(webpEx.getMessage().contains("WebP"));
    }
}
