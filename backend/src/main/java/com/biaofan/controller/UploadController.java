package com.biaofan.controller;

import com.biaofan.dto.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;

/**
 * 文件上传 Controller
 * - POST /api/upload/image: 上传图片
 *   - 存储到 app.upload.dir（默认 ./uploads，生产环境通过环境变量 UPLOAD_DIR 指定）下的日期子目录
 *   - 最大 10MB，支持 jpg/png/gif/webp/bmp，按文件头识别格式，不信任客户端声明的类型
 *   - 返回相对访问 URL（/uploads/yyyyMMdd/文件名），由 WebMvcConfig 映射为静态资源
 */
@Slf4j
@RestController
@RequestMapping("/api/upload")
@RequiredArgsConstructor
public class UploadController {

    /** 上传根目录，WebMvcConfig 以同一配置提供静态访问 */
    @Value("${app.upload.dir:./uploads}")
    private String uploadDir;

    private static final long MAX_SIZE = 10 * 1024 * 1024;
    private static final DateTimeFormatter DATE_DIR_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    /**
     * 上传图片
     * @param file 图片文件（支持JPG、PNG、GIF、WebP、BMP，最大10MB）
     * @return 上传结果，包含文件访问路径
     */
    @PostMapping("/image")
    public Result<Map<String, String>> uploadImage(
            @AuthenticationPrincipal Long userId,
            @RequestParam("file") MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return Result.fail(400, "文件不能为空");
        }
        if (file.getSize() > MAX_SIZE) {
            return Result.fail(400, "文件大小不能超过 10MB");
        }

        // 读取文件头判断真实格式，扩展名由服务端决定
        String extension;
        try (InputStream in = file.getInputStream()) {
            extension = detectImageExtension(in.readNBytes(12));
        }
        if (extension == null) {
            return Result.fail(400, "只支持 jpg / png / gif / webp / bmp 格式的图片");
        }

        // 日期子目录 + 随机文件名，不使用客户端提供的文件名
        String dateDir = LocalDate.now().format(DATE_DIR_FORMATTER);
        Path dir = Paths.get(uploadDir).toAbsolutePath().normalize().resolve(dateDir);
        Files.createDirectories(dir);
        String filename = UUID.randomUUID().toString().replace("-", "") + extension;
        Path target = dir.resolve(filename);
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, target);
        }

        String url = "/uploads/" + dateDir + "/" + filename;
        return Result.ok(Map.of("url", url));
    }

    /**
     * 根据文件头识别图片格式，返回扩展名；无法识别返回 null
     */
    static String detectImageExtension(byte[] header) {
        if (header == null) {
            return null;
        }
        if (startsWith(header, 0xFF, 0xD8, 0xFF)) {
            return ".jpg";
        }
        if (startsWith(header, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return ".png";
        }
        if (startsWith(header, 'G', 'I', 'F', '8')) {
            return ".gif";
        }
        if (startsWith(header, 'B', 'M')) {
            return ".bmp";
        }
        // RIFF????WEBP
        if (header.length >= 12 && startsWith(header, 'R', 'I', 'F', 'F')
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
            return ".webp";
        }
        return null;
    }

    private static boolean startsWith(byte[] data, int... expected) {
        if (data.length < expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (data[i] != (byte) expected[i]) {
                return false;
            }
        }
        return true;
    }
}
