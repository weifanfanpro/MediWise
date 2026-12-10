package com.mediwise.controller.app;

import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * App 媒体同源代理：把 MinIO 对象经 API 端口吐出。
 * <p>联调场景下 App 只 reverse 了 8080，手机往往访问不到 MinIO 的 :9000；
 * 封面/头像等直链因此空白。统一走 {@code /api/app/media/{bucket}/**}。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@RestController
@RequestMapping("/api/app/media")
@RequiredArgsConstructor
public class AppMediaController {

    private final MinioClient minioClient;

    @Value("${minio.bucket-avatars}")
    private String bucketAvatars;

    @Value("${minio.bucket-scans}")
    private String bucketScans;

    @Value("${minio.bucket-mall}")
    private String bucketMall;

    @Value("${minio.bucket-feedback}")
    private String bucketFeedback;

    /**
     * 按桶 + 对象路径流式输出。
     * <p>示例：{@code GET /api/app/media/mediwise-mall/products/temp/xxx.jpg}</p>
     *
     * @param bucket     MinIO 桶名（仅允许配置中的业务桶）
     * @param objectPath 对象相对路径（含前导 {@code /}，由 Spring PathPattern 注入）
     * @param response   HTTP 响应
     */
    @GetMapping("/{bucket}/{*objectPath}")
    public void stream(
            @PathVariable String bucket,
            @PathVariable String objectPath,
            HttpServletResponse response
    ) throws Exception {
        Set<String> allowed = Set.of(bucketAvatars, bucketScans, bucketMall, bucketFeedback);
        if (!allowed.contains(bucket)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        // {*objectPath} 形如 /products/temp/a.jpg
        String object = URLDecoder.decode(objectPath, StandardCharsets.UTF_8);
        if (object.startsWith("/")) {
            object = object.substring(1);
        }
        if (!StringUtils.hasText(object) || object.contains("..")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        try {
            StatObjectResponse stat = minioClient.statObject(
                    StatObjectArgs.builder().bucket(bucket).object(object).build());
            String contentType = stat.contentType();
            if (!StringUtils.hasText(contentType) || MediaType.APPLICATION_OCTET_STREAM_VALUE.equals(contentType)) {
                contentType = guessContentType(object);
            }
            response.setContentType(contentType);
            response.setHeader(HttpHeaders.CACHE_CONTROL, "public, max-age=86400");
            if (stat.size() > 0) {
                response.setContentLengthLong(stat.size());
            }

            try (InputStream in = minioClient.getObject(
                    GetObjectArgs.builder().bucket(bucket).object(object).build())) {
                in.transferTo(response.getOutputStream());
                response.flushBuffer();
            }
        } catch (Exception e) {
            log.warn("媒体代理失败 bucket={} object={}: {}", bucket, object, e.getMessage());
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        }
    }

    private static String guessContentType(String object) {
        String lower = object.toLowerCase();
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG_VALUE;
        }
        if (lower.endsWith(".gif")) {
            return MediaType.IMAGE_GIF_VALUE;
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".jpeg") || lower.endsWith(".jpg")) {
            return MediaType.IMAGE_JPEG_VALUE;
        }
        return MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }
}
