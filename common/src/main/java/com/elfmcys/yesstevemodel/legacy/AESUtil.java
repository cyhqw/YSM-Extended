package com.elfmcys.yesstevemodel.legacy;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.AlgorithmParameterSpec;

public final class AESUtil {
    public static byte[] encrypt(SecretKey key, AlgorithmParameterSpec iv, byte[] input) throws GeneralSecurityException {
        return crypt(Cipher.ENCRYPT_MODE, key, iv, input);
    }

    public static byte[] decrypt(SecretKey key, AlgorithmParameterSpec iv, byte[] input) throws GeneralSecurityException {
        return crypt(Cipher.DECRYPT_MODE, key, iv, input);
    }

    private static byte[] crypt(int mode, SecretKey key, AlgorithmParameterSpec iv, byte[] input) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(mode, key, iv);
        return cipher.doFinal(input);
    }

    public static SecretKey generateKey() {
        KeyGenerator generator = null;
        try {
            generator = KeyGenerator.getInstance("AES");
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
        generator.init(128);
        return generator.generateKey();
    }

    public static SecretKey getKey(byte[] bytes) {
        return new SecretKeySpec(bytes, "AES");
    }

    public static IvParameterSpec generateIv() {
        byte[] iv = new byte[16];
        new SecureRandom().nextBytes(iv);
        return new IvParameterSpec(iv);
    }
}
