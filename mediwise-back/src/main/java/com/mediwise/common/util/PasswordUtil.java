package com.mediwise.common.util;

import lombok.extern.slf4j.Slf4j;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * 密码哈希工具：PBKDF2-HMAC-SHA256 + 随机盐，迭代 12 万次。
 * <p>存储格式：{@code pbkdf2$迭代次数$盐(Base64)$哈希(Base64)}。
 * 盐与迭代次数随哈希一起存储，因此后续调高迭代次数也能校验历史密码。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Slf4j
public final class PasswordUtil {

    /** PBKDF2 算法全称，由 JDK 的 SecretKeyFactory 提供 */
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";

    /** 默认迭代次数；120000 次在手机/服务端约耗时几十毫秒，兼顾安全与登录体验 */
    private static final int ITERATIONS = 120_000;

    /** 派生密钥长度（bit），256 位与 HMAC-SHA256 输出一致 */
    private static final int KEY_LENGTH = 256;

    /** 盐长度（字节），16 字节即 128 位随机数 */
    private static final int SALT_LENGTH = 16;

    /** 存储格式前缀，用于日后平滑升级哈希算法 */
    private static final String PREFIX = "pbkdf2";

    /** 存储格式的分隔符，盐和哈希本身是 Base64，不会包含 $ */
    private static final String SEPARATOR = "\\$";

    /** 存储字段个数：算法 + 迭代次数 + 盐 + 哈希 */
    private static final int PART_COUNT = 4;

    /** 校验失败时的统一提示，避免把「账号不存在」和「密码错误」区分开 */
    private static final String INVALID_STORED_FORMAT = "密码哈希格式非法";

    /** 生成随机盐的安全随机数源，避免盐可预测导致彩虹表攻击 */
    private static final SecureRandom RANDOM = new SecureRandom();

    /** 工具类禁止实例化。 */
    private PasswordUtil() {
    }

    /**
     * 生成密码哈希。
     *
     * @param rawPassword 用户输入的明文密码，调用方需保证非空
     * @return 形如 {@code pbkdf2$120000$saltBase64$hashBase64} 的可入库字符串
     * @throws IllegalStateException 当前 JVM 不支持 PBKDF2WithHmacSHA256 时抛出
     */
    public static String hash(String rawPassword) {
        byte[] salt = new byte[SALT_LENGTH];
        RANDOM.nextBytes(salt);
        byte[] derived = pbkdf2(rawPassword, salt, ITERATIONS);
        Base64.Encoder enc = Base64.getEncoder();
        return PREFIX + "$" + ITERATIONS + "$" + enc.encodeToString(salt) + "$" + enc.encodeToString(derived);
    }

    /**
     * 校验密码。
     * <p>用恒定时间比较，避免攻击者通过响应耗时逐位猜出哈希；
     * 任何解析异常都只返回 false，绝不把细节抛给调用方，防止信息泄露。</p>
     *
     * @param rawPassword 用户输入的明文密码
     * @param stored      数据库中保存的哈希串
     * @return 校验通过返回 true；任一参数为空、格式非法或密码不符均返回 false
     */
    public static boolean verify(String rawPassword, String stored) {
        // 账号无密码或前端未传密码，一律视为校验失败
        if (rawPassword == null || rawPassword.isEmpty() || stored == null) {
            return false;
        }
        try {
            String[] parts = stored.split(SEPARATOR);
            if (parts.length != PART_COUNT || !PREFIX.equals(parts[0])) {
                log.warn("密码校验跳过：{}", INVALID_STORED_FORMAT);
                return false;
            }
            int iterations = Integer.parseInt(parts[1]);
            Base64.Decoder dec = Base64.getDecoder();
            byte[] salt = dec.decode(parts[2]);
            byte[] expected = dec.decode(parts[3]);
            byte[] actual = pbkdf2(rawPassword, salt, iterations);
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception e) {
            log.warn("密码校验异常: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 按 PBKDF2 派生密钥。
     *
     * @param rawPassword 明文密码
     * @param salt        随机盐
     * @param iterations  迭代次数，从存储串中读取以兼容历史数据
     * @return 派生出的密钥字节
     * @throws IllegalStateException 当前 JVM 不支持该算法时抛出
     */
    private static byte[] pbkdf2(String rawPassword, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(rawPassword.toCharArray(), salt, iterations, KEY_LENGTH);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            // 属于部署环境的硬性问题，不是用户输入问题，必须暴露为系统异常而不是「密码错误」
            throw new IllegalStateException("密码加密失败", e);
        } finally {
            // 及时清空密钥材料（PBEKeySpec 内部持有明文副本）
            spec.clearPassword();
        }
    }
}
