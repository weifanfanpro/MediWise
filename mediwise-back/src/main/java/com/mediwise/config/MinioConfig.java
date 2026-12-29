package com.mediwise.config;

import com.mediwise.common.util.MinioUtil;
import io.minio.MinioClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 注册 MinIO 客户端，并在启动时初始化业务桶。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Configuration
public class MinioConfig {

    /** MinIO 服务访问地址（配置项 {@code minio.endpoint}） */
    @Value("${minio.endpoint}")
    private String endpoint;

    /** MinIO 访问密钥 Access Key（配置项 {@code minio.access-key}） */
    @Value("${minio.access-key}")
    private String accessKey;

    /** MinIO 私有密钥 Secret Key（配置项 {@code minio.secret-key}） */
    @Value("${minio.secret-key}")
    private String secretKey;

    /**
     * 创建 MinIO 客户端单例 Bean，使用配置的对象存储地址与 Access/Secret 凭证。
     *
     * @return 可注入使用的 {@link MinioClient} 实例
     */
    @Bean
    public MinioClient minioClient() {
        return MinioClient.builder()
                .endpoint(endpoint)
                .credentials(accessKey, secretKey)
                .build();
    }

    /**
     * 注册应用启动后执行的桶初始化任务：在 Spring 容器启动完成、正式对外提供服务前确保业务桶就绪。
     * <p>桶初始化内部失败只记日志不抛异常，因此不会阻断应用启动。</p>
     *
     * @param minioUtil MinIO 封装工具，提供 {@link MinioUtil#initBuckets()} 方法
     * @return 启动阶段执行的 {@link CommandLineRunner}
     */
    @Bean
    public CommandLineRunner initMinioBuckets(MinioUtil minioUtil) {
        return args -> minioUtil.initBuckets();
    }
}
