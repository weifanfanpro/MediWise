package com.mediwise.common.util;

import io.minio.*;
import io.minio.http.Method;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import com.mediwise.common.exception.BizException;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * MinIO 桶初始化、头像/扫药图上传统一封装。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MinioUtil {

    /** MinIO 对象存储客户端，由 {@link com.mediwise.config.MinioConfig} 创建并注入 */
    private final MinioClient minioClient;

    /** 用户头像存储桶名称（配置项 {@code minio.bucket-avatars}） */
    @Value("${minio.bucket-avatars}")
    private String bucketAvatars;

    /** 扫药图片存储桶名称（配置项 {@code minio.bucket-scans}） */
    @Value("${minio.bucket-scans}")
    private String bucketScans;

    /** 商城商品图片存储桶名称（配置项 {@code minio.bucket-mall}） */
    @Value("${minio.bucket-mall}")
    private String bucketMall;

    /** 药品库图片存储桶名称（配置项 {@code minio.bucket-medicine}） */
    @Value("${minio.bucket-medicine}")
    private String bucketMedicine;

    /** 意见反馈图片存储桶名称（配置项 {@code minio.bucket-feedback}） */
    @Value("${minio.bucket-feedback}")
    private String bucketFeedback;

    /** MinIO 外部访问根地址（配置项 {@code minio.endpoint}），用于拼接对象公开访问 URL */
    @Value("${minio.endpoint}")
    private String endpoint;

    /**
     * 初始化头像、扫药、商城、药品库、反馈 5 个业务桶。
     * <p>逐个创建并刷新公开读策略；单个桶失败仅记录错误日志，不抛出异常、不阻断应用启动。</p>
     */
    public void initBuckets() {
        createBucketIfNotExists(bucketAvatars);
        createBucketIfNotExists(bucketScans);
        createBucketIfNotExists(bucketMall);
        createBucketIfNotExists(bucketMedicine);
        createBucketIfNotExists(bucketFeedback);
    }

    /**
     * 若桶不存在则创建桶，并设置允许匿名读取（{@code s3:GetObject}）的公开访问策略。
     * <p>所有 MinIO 交互异常均捕获后记录日志，不向上抛出；匿名公开读意味着桶内对象 URL 可被任何人直接访问。</p>
     *
     * @param bucketName 桶名称
     */
    private void createBucketIfNotExists(String bucketName) {
        try {
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
                log.info("创建Bucket: {}", bucketName);
            }
            // 始终更新策略，确保公开访问
            String policy = """
                    {
                      "Version": "2012-10-17",
                      "Statement": [{
                        "Effect": "Allow",
                        "Principal": {"AWS": ["*"]},
                        "Action": ["s3:GetObject"],
                        "Resource": ["arn:aws:s3:::%s/*"]
                      }]
                    }
                    """.formatted(bucketName);
            minioClient.setBucketPolicy(SetBucketPolicyArgs.builder().bucket(bucketName).config(policy).build());
            log.info("设置Bucket公开访问策略: {}", bucketName);
        } catch (Exception e) {
            log.error("检查/创建Bucket失败: {}", bucketName, e);
        }
    }

    /**
     * 上传用户头像到头像桶，对象路径为 {@code <userId>/avatar_<时间戳>.<扩展名>}（同名不同内容不会覆盖）。
     *
     * @param file   上传的头像文件
     * @param userId 用户主键，作为对象前缀目录
     * @return 可直接访问的公开 URL
     * @throws BizException 对象存储写入失败时抛出（文案 {@link com.mediwise.common.exception.ExceptionMessageConstants#MINIO_UPLOAD_FAILED}）
     */
    public String uploadAvatar(MultipartFile file, String userId) {
        String objectName = userId + "/avatar_" + System.currentTimeMillis() + getExtension(file.getOriginalFilename());
        return uploadFile(bucketAvatars, objectName, file);
    }

    /**
     * 上传扫药图片到扫药桶，对象路径为 {@code <userId>/<yyyy-MM-dd>/<UUID>.<扩展名>}。
     *
     * @param file   上传的药盒/药品图片文件
     * @param userId 用户主键，作为一级目录
     * @return 上传后的访问 URL（私有读取场景可再用 {@link #extractObjectNameFromUrl(String)} 提取对象名换预签名 URL）
     * @throws BizException 对象存储写入失败时抛出
     */
    public String uploadScan(MultipartFile file, String userId) {
        String date = ChinaTimeUtil.todayString();
        String objectName = userId + "/" + date + "/" + UUID.randomUUID() + getExtension(file.getOriginalFilename());
        return uploadFile(bucketScans, objectName, file);
    }

    /**
     * 上传商城商品图片到商城桶，对象路径为 {@code products/<productId>/<UUID>.<扩展名>}。
     *
     * @param file      商品图片文件
     * @param productId 商品 ID
     * @return 可直接访问的公开 URL
     * @throws BizException 对象存储写入失败时抛出
     */
    public String uploadMallImage(MultipartFile file, String productId) {
        String objectName = "products/" + productId + "/" + UUID.randomUUID() + getExtension(file.getOriginalFilename());
        return uploadFile(bucketMall, objectName, file);
    }

    /**
     * 药品库图片上传，对象名为 {@code <UUID>.<扩展名>}，返回可直接访问的公开 URL。
     *
     * @param file 药品图片文件
     * @return 可直接访问的公开 URL
     * @throws BizException 对象存储写入失败时抛出
     */
    public String uploadMedicineImage(MultipartFile file) {
        String objectName = UUID.randomUUID() + getExtension(file.getOriginalFilename());
        return uploadFile(bucketMedicine, objectName, file);
    }

    /**
     * 上传用户反馈图片到反馈桶，对象路径为 {@code <userId>/<yyyy-MM-dd>/<UUID>.<扩展名>}。
     *
     * @param file   反馈图片文件
     * @param userId 用户主键
     * @return 上传后的访问 URL
     * @throws BizException 对象存储写入失败时抛出
     */
    public String uploadFeedback(MultipartFile file, String userId) {
        String date = ChinaTimeUtil.todayString();
        String objectName = userId + "/" + date + "/" + UUID.randomUUID() + getExtension(file.getOriginalFilename());
        return uploadFile(bucketFeedback, objectName, file);
    }

    /**
     * 执行实际上传：流式写入对象存储（未知分块大小由客户端自动分片），失败时包装为统一业务异常。
     *
     * @param bucketName 目标桶名称
     * @param objectName 桶内对象完整路径
     * @param file       待上传文件，使用其输入流与 Content-Type 元数据
     * @return {@code <endpoint>/<bucketName>/<objectName>} 形式的访问 URL
     * @throws BizException 上传过程发生任何异常时抛出，底层异常仅写服务端日志
     */
    private String uploadFile(String bucketName, String objectName, MultipartFile file) {
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucketName)
                    .object(objectName)
                    .stream(file.getInputStream(), file.getSize(), -1)
                    .contentType(file.getContentType())
                    .build());
            return endpoint + "/" + bucketName + "/" + objectName;
        } catch (Exception e) {
            log.error("上传文件失败: {}", objectName, e);
            throw new BizException(MINIO_UPLOAD_FAILED);
        }
    }

    /**
     * 生成指定对象的临时下载预签名 URL（HTTP GET，有效期 7 天，即 S3 协议允许的最长有效期）。
     * <p>生成失败时捕获异常并记录日志，返回 null 而不抛出。</p>
     *
     * @param bucketName 桶名称
     * @param objectName 桶内对象路径
     * @return 带签名的临时 URL，生成失败时为 null
     */
    public String getPresignedUrl(String bucketName, String objectName) {
        try {
            return minioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.GET)
                            .bucket(bucketName)
                            .object(objectName)
                            .expiry(7, TimeUnit.DAYS)
                            .build());
        } catch (Exception e) {
            log.error("获取预签名URL失败", e);
            return null;
        }
    }

    /**
     * 为扫药桶中的对象生成 7 天有效的临时下载 URL。
     *
     * @param objectName 扫药桶内对象路径
     * @return 带签名的临时 URL，生成失败时为 null
     */
    public String getPresignedScanUrl(String objectName) {
        return getPresignedUrl(bucketScans, objectName);
    }

    /**
     * 从扫药桶完整 URL 中剥离 {@code <endpoint>/<扫药桶名>/} 前缀，还原对象路径。
     *
     * @param url 扫药图片完整访问 URL
     * @return 桶内对象路径；url 为 null 或不属于当前配置的扫药桶地址前缀时返回 null
     */
    public String extractObjectNameFromUrl(String url) {
        String prefix = endpoint + "/" + bucketScans + "/";
        if (url != null && url.startsWith(prefix)) {
            return url.substring(prefix.length());
        }
        return null;
    }

    /**
     * 提取原始文件名的扩展名（含小数点），未提供文件名或不含扩展名时默认 {@code .jpg}。
     *
     * @param filename 原始文件名，可为 null
     * @return 形如 {@code .png} 的扩展名，兜底为 {@code .jpg}
     */
    private String getExtension(String filename) {
        if (filename == null) return ".jpg";
        int idx = filename.lastIndexOf('.');
        return idx >= 0 ? filename.substring(idx) : ".jpg";
    }
}
