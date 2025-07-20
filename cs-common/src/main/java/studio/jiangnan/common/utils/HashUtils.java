package studio.jiangnan.common.utils;

import com.google.common.hash.Hashing; // 使用Google Guava库，简洁高效

import java.nio.charset.StandardCharsets;

/**
 * 哈希计算工具类
 */
public class HashUtils {

    /**
     * 计算给定字符串的 SHA-256 哈希值。
     *
     * @param input 原始输入字符串
     * @return 64个字符的十六进制哈希字符串
     */
    public static String sha256(String input) {
        if (input == null) {
            return "";
        }
        return Hashing.sha256()
                .hashString(input, StandardCharsets.UTF_8)
                .toString();
    }
}