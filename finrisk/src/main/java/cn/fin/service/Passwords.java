package cn.fin.service;

import java.security.*;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** 密码验证。每个密码独立生成随机盐，仅保存派生值与算法参数。 */
final class Passwords {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ITERATIONS = 600_000;

    // raw 用户输入，salt 随机盐，rounds 迭代次数。
    private static byte[] derive(String raw, byte[] salt, int rounds) {
        var spec = new PBEKeySpec(raw.toCharArray(), salt, rounds, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("密码服务不可用", ex);
        } finally {
            spec.clearPassword();
        }
    }

    static String hash(String raw) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        var enc = Base64.getEncoder();
        return "pbkdf2-sha256$" + ITERATIONS + "$" + enc.encodeToString(salt)
                + "$" + enc.encodeToString(derive(raw, salt, ITERATIONS));
    }

    // parts 密码记录的各段，dec 为 Base64 解码器。
    static boolean matches(String raw, String stored) {
        if (raw == null || raw.length() > 128) return false;
        var parts = stored.split("\\$");
        var dec = Base64.getDecoder();
        return parts.length == 4 && "pbkdf2-sha256".equals(parts[0]) &&
                MessageDigest.isEqual(dec.decode(parts[3]),
                        derive(raw, dec.decode(parts[2]), Integer.parseInt(parts[1])));
    }
}
