package com.example.ssd_test;

import org.bouncycastle.crypto.engines.SM4Engine;
import org.bouncycastle.crypto.modes.CBCBlockCipher;
import org.bouncycastle.crypto.paddings.PKCS7Padding;
import org.bouncycastle.crypto.paddings.PaddedBufferedBlockCipher;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.crypto.params.ParametersWithIV;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.SecureRandom;

public class SM4Utils {
    private static final int BLOCK_SIZE = 16;

    // 加密文件
    public static void encryptFile(File inputFile, File outputFile, byte[] key, byte[] iv) throws Exception {
        processFile(inputFile, outputFile, key, iv, true);
    }

    // 解密文件
    public static void decryptFile(File inputFile, File outputFile, byte[] key, byte[] iv) throws Exception {
        processFile(inputFile, outputFile, key, iv, false);
    }

    // 核心处理方法
    private static void processFile(File inputFile, File outputFile, byte[] key, byte[] iv, boolean forEncryption) throws Exception {
        PaddedBufferedBlockCipher cipher = new PaddedBufferedBlockCipher(new CBCBlockCipher(new SM4Engine()), new PKCS7Padding());
        cipher.init(forEncryption, new ParametersWithIV(new KeyParameter(key), iv));

        try (FileInputStream fis = new FileInputStream(inputFile);
             FileOutputStream fos = new FileOutputStream(outputFile)) {

            byte[] buffer = new byte[BLOCK_SIZE * 1024];
            byte[] output = new byte[cipher.getOutputSize(buffer.length)];

            int bytesRead;
            while ((bytesRead = fis.read(buffer)) != -1) {
                int processed = cipher.processBytes(buffer, 0, bytesRead, output, 0);
                fos.write(output, 0, processed);
            }

            int finalBytes = cipher.doFinal(output, 0);
            fos.write(output, 0, finalBytes);
        }
    }

    // 生成随机密钥（128 位）
    public static byte[] generateKey() {
        byte[] key = new byte[16];
        new SecureRandom().nextBytes(key);
        return key;
    }

    // 生成随机 IV
    public static byte[] generateIV() {
        byte[] iv = new byte[16];
        new SecureRandom().nextBytes(iv);
        return iv;
    }
}
