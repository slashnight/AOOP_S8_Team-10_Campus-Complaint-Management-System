package com.campusresolve.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;

/**
 * Pure Java RFC 6238 TOTP MFA & QR Code generator compatible with
 * Google Authenticator, Microsoft Authenticator, Authy, and other TOTP apps.
 */
@Service
public class TotpMfaService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int SECRET_BYTE_LENGTH = 20;
    private static final int TIME_STEP_SECONDS = 30;
    private static final int CODE_DIGITS = 6;
    // Allow +-4 steps (+-2 minutes) to tolerate minor clock drift while limiting brute-force window
    private static final int ALLOWED_TIME_STEP_DRIFT = 4;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Value("${app.mfa.issuer:CampusResolve}")
    private String issuer;

    public String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(bytes);
        return base32Encode(bytes);
    }

    /**
     * Builds a strict Key-URI-Format otpauth:// URI:
     * otpauth://totp/CampusResolve-Teacher:user%40college.edu?secret=BASE32&issuer=CampusResolve-Teacher
     * Using a literal ':' and role-specific issuer prevents Google/Microsoft Authenticator
     * from overwriting an existing Student entry or rejecting encoded parentheses.
     */
    public String buildOtpAuthUri(String email, String roleLabel, String secret) {
        String cleanRole = (roleLabel != null && !roleLabel.isBlank())
                ? "-" + roleLabel.trim().substring(0, 1).toUpperCase() + roleLabel.trim().substring(1).toLowerCase()
                : "";
        String distinctIssuer = issuer + cleanRole;
        String encodedIssuer = urlEncode(distinctIssuer);
        String encodedAccount = urlEncode(email.trim().toLowerCase());
        String cleanSecret = secret.trim().replace("=", "").replace(" ", "").toUpperCase();

        return "otpauth://totp/" + encodedIssuer + ":" + encodedAccount
                + "?secret=" + cleanSecret
                + "&issuer=" + encodedIssuer;
    }

    public String generateQrCodeDataUrl(String otpAuthUri) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, 2);

            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix bitMatrix = writer.encode(otpAuthUri, BarcodeFormat.QR_CODE, 280, 280, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(bitMatrix, "PNG", out);
            String base64 = Base64.getEncoder().encodeToString(out.toByteArray());
            return "data:image/png;base64," + base64;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate MFA QR code", e);
        }
    }

    public boolean verifyCode(String base32Secret, String rawCode) {
        if (base32Secret == null || rawCode == null) {
            return false;
        }
        String code = rawCode.replaceAll("[\\s-]", "");
        if (!code.matches("\\d{6}")) {
            return false;
        }
        long currentBucket = Instant.now().getEpochSecond() / TIME_STEP_SECONDS;
        byte[] candidateBytes = code.getBytes(StandardCharsets.UTF_8);
        boolean matched = false;
        for (long offset = -ALLOWED_TIME_STEP_DRIFT; offset <= ALLOWED_TIME_STEP_DRIFT; offset++) {
            String expected = generateTotpForBucket(base32Secret, currentBucket + offset);
            if (MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), candidateBytes)) {
                matched = true;
            }
        }
        return matched;
    }

    public String generateCurrentCode(String base32Secret) {
        long currentBucket = Instant.now().getEpochSecond() / TIME_STEP_SECONDS;
        return generateTotpForBucket(base32Secret, currentBucket);
    }

    private String generateTotpForBucket(String base32Secret, long bucket) {
        try {
            byte[] key = base32Decode(base32Secret);
            byte[] data = ByteBuffer.allocate(8).putLong(bucket).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);

            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % (int) Math.pow(10, CODE_DIGITS);
            return String.format("%0" + CODE_DIGITS + "d", otp);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compute TOTP code", e);
        }
    }

    private String base32Encode(byte[] data) {
        StringBuilder result = new StringBuilder();
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int index = (buffer >> (bitsLeft - 5)) & 0x1F;
                result.append(BASE32_ALPHABET.charAt(index));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            int index = (buffer << (5 - bitsLeft)) & 0x1F;
            result.append(BASE32_ALPHABET.charAt(index));
        }
        return result.toString();
    }

    private byte[] base32Decode(String base32) {
        String normalized = base32.trim().replace("=", "").replace(" ", "").toUpperCase();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0;
        int bitsLeft = 0;
        for (char c : normalized.toCharArray()) {
            int val = BASE32_ALPHABET.indexOf(c);
            if (val < 0) continue;
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out.write((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return out.toByteArray();
    }

    private String urlEncode(String val) {
        return URLEncoder.encode(val, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
