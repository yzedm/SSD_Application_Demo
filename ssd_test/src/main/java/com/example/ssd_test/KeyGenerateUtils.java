package com.example.ssd_test;

import java.security.SecureRandom;

public class KeyGenerateUtils {

    private static final String SM4_ALGORITHM = "SM4/CBC/PKCS5Padding";
    private static final int IV_LENGTH = 16;

    // 模拟密钥获取（真实环境替换此逻辑）
    public static byte[] getSimulatedKey() {
        // 16字节 = 128位
        return hexToBytes("0123456789abcdeffedcba9876543210");
    }

    private static byte[] hexToBytes(String hex) {
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            out[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                    + Character.digit(hex.charAt(i+1), 16));
        }
        return out;
    }


    private static byte[] generateRandomIV() {
        byte[] iv = new byte[IV_LENGTH];
        new SecureRandom().nextBytes(iv);
        return iv;
    }
}
