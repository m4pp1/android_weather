package com.mappy.weather.common;

import android.annotation.SuppressLint;
import android.util.Log;

import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

import javax.crypto.BadPaddingException;
import javax.crypto.Cipher;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.KeyGenerator;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

// bare minimum effort to avoid apk scanners finding my keys.
public class Crypt
{
    private static final String TAG = "Common.Crypt";

    // https://developer.android.com/privacy-and-security/cryptography
    // passes "AES/CBC/PKCS5PADDING" to getInstance(), but i cba mucking about with IVs too
    private static final String Algorithm = "AES";
    private static final String Key = String.format("%16s", "supersharpshoot");

    static SecretKey GetKey() throws NoSuchAlgorithmException
    {
        KeyGenerator keygen = KeyGenerator.getInstance(Algorithm);
        keygen.init(256);
        byte[] keyBytes = Key.getBytes();
        return new SecretKeySpec(keyBytes, Algorithm);
    }

    static public String Encrypt(String plainText) throws NoSuchPaddingException, NoSuchAlgorithmException, InvalidKeyException, IllegalBlockSizeException, BadPaddingException
    {
        @SuppressLint("GetInstance") Cipher cipher = Cipher.getInstance(/*"AES/CBC/PKCS5PADDING"*/Algorithm);
        cipher.init(Cipher.ENCRYPT_MODE, GetKey());
        byte[] cipherText = cipher.doFinal(plainText.getBytes());
        return Base64.getEncoder().encodeToString(cipherText);
    }

    static public String Decrypt(String cipherText) throws NoSuchPaddingException, NoSuchAlgorithmException, InvalidKeyException, IllegalBlockSizeException, BadPaddingException
    {
        @SuppressLint("GetInstance") Cipher cipher = Cipher.getInstance(/*"AES/CBC/PKCS5PADDING"*/Algorithm);
        cipher.init(Cipher.DECRYPT_MODE, GetKey());

        byte[] base64Bytes = Base64.getDecoder().decode(cipherText);
        byte[] decryptedBytes = cipher.doFinal(base64Bytes);
        return new String(decryptedBytes);
    }

    static public void Test(String plainText)
    {
        //Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
        try
        {
            String cipherBase64 = Encrypt(plainText);
            Log.d(TAG, cipherBase64);

            String decryptedString = Decrypt(cipherBase64);
            Log.d(TAG, decryptedString);
        }
        catch (Exception e)
        {
            Log.e(TAG, e.toString());
        }
    }
}
