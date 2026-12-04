package com.campusresolve.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * Provides multi-layer cryptographic protection for Complaint Portal credentials:
 * 1. AES-256-GCM authenticated encryption at rest for Staff ID & Email in the database and configuration.
 * 2. RSA-2048 OAEP (SHA-256) asymmetric transport encryption so login payloads are encrypted in the browser.
 * 3. Constant-time byte comparison to prevent timing side-channel leaks.
 */
@Service
public class CredentialCryptoService {

    public static final String ENC_PREFIX = "ENCv1:";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final byte[] KDF_SALT = "CampusResolve-StaffVault-Salt-v1".getBytes(StandardCharsets.UTF_8);

    private final SecretKey aesKey;
    private final KeyPair rsaKeyPair;
    private final SecureRandom secureRandom = new SecureRandom();

    public CredentialCryptoService(
            @Value("${app.crypto.master-secret:CampusResolveVaultMasterKey2026#AES256GCM!Sovereign}") String masterSecret) {
        this.aesKey = deriveAes256Key(masterSecret);
        this.rsaKeyPair = generateRsa2048KeyPair();
        AesGcmAttributeConverter.registerInstance(this);
    }

    private SecretKey deriveAes256Key(String secret) {
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            PBEKeySpec spec = new PBEKeySpec(secret.toCharArray(), KDF_SALT, 65536, 256);
            byte[] keyBytes = factory.generateSecret(spec).getEncoded();
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize AES-256 vault key", e);
        }
    }

    private KeyPair generateRsa2048KeyPair() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048, new SecureRandom());
            return kpg.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize RSA-2048 transport keypair", e);
        }
    }

    public boolean isEncrypted(String value) {
        return value != null && value.startsWith(ENC_PREFIX);
    }

    /**
     * Encrypts plaintext using AES-256-GCM with a fresh 96-bit cryptographic IV.
     */
    public String encryptAtRest(String plaintext) {
        if (plaintext == null) return null;
        if (isEncrypted(plaintext)) return plaintext;
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);

            return ENC_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            throw new IllegalStateException("AES-256-GCM encryption failed", e);
        }
    }

    /**
     * Decrypts an ENCv1: AES-256-GCM value in memory only for authentication verification.
     */
    public String decryptAtRest(String storedValue) {
        if (storedValue == null) return null;
        if (!isEncrypted(storedValue)) return storedValue;
        try {
            byte[] combined = Base64.getDecoder().decode(storedValue.substring(ENC_PREFIX.length()));
            byte[] iv = Arrays.copyOfRange(combined, 0, GCM_IV_LENGTH);
            byte[] ciphertext = Arrays.copyOfRange(combined, GCM_IV_LENGTH, combined.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plainBytes = cipher.doFinal(ciphertext);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("AES-256-GCM decryption failed", e);
        }
    }

    /**
     * Returns SPKI Base64-encoded RSA-2048 public key for browser Web Crypto RSA-OAEP encryption.
     */
    public String getPublicKeySpkiBase64() {
        return Base64.getEncoder().encodeToString(rsaKeyPair.getPublic().getEncoded());
    }

    /**
     * Encrypts plaintext JSON with the server RSA-2048 OAEP (SHA-256) public key (useful for tests/clients).
     */
    public String encryptRsaOaepPayload(String jsonPayload) {
        try {
            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
            OAEPParameterSpec oaepParams = new OAEPParameterSpec(
                    "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
            cipher.init(Cipher.ENCRYPT_MODE, rsaKeyPair.getPublic(), oaepParams);
            byte[] encrypted = cipher.doFinal(jsonPayload.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to encrypt RSA-OAEP payload", e);
        }
    }

    /**
     * Decrypts browser Web Crypto RSA-OAEP (SHA-256) encrypted login payload.
     */
    public String decryptRsaOaepPayload(String base64Ciphertext) {
        try {
            byte[] cipherBytes = Base64.getDecoder().decode(base64Ciphertext);
            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
            OAEPParameterSpec oaepParams = new OAEPParameterSpec(
                    "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
            cipher.init(Cipher.DECRYPT_MODE, rsaKeyPair.getPrivate(), oaepParams);
            byte[] plainBytes = cipher.doFinal(cipherBytes);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid encrypted credential payload", e);
        }
    }

    /**
     * Constant-time case-insensitive string equality check.
     */
    public boolean constantTimeEqualsIgnoreCase(String a, String b) {
        if (a == null || b == null) return false;
        byte[] aBytes = sha256(a.trim().toLowerCase());
        byte[] bBytes = sha256(b.trim().toLowerCase());
        return MessageDigest.isEqual(aBytes, bBytes);
    }

    public String sha256Hex(String input) {
        byte[] digest = sha256(input == null ? "" : input.trim().toLowerCase());
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private byte[] sha256(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(KDF_SALT);
            return md.digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
