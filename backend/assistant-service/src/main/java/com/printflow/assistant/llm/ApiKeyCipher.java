package com.printflow.assistant.llm;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** AES-256-GCM encryption of provider API keys at rest. The master key comes from the environment, never from the database. */
@Component
public class ApiKeyCipher {
    private static final SecureRandom RNG = new SecureRandom();
    private final SecretKeySpec key;

    public ApiKeyCipher(@Value("${assistant.secret-key:}") String master, @Value("${assistant.allow-insecure-key:false}") boolean insecureOk) {
        if (!insecureOk && (master == null || master.length() < 16 || master.toLowerCase().contains("change-me") || master.equals("dev-only-change-me")))
            throw new IllegalStateException("ASSISTANT_SECRET_KEY is missing, too short (min 16 characters) or still a placeholder. Set a long random value in .env. For local development only, ASSISTANT_ALLOW_INSECURE_KEY=true disables this check.");
        try {
            this.key = new SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(master.getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) return null;
        try {
            byte[] iv = new byte[12]; RNG.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length); System.arraycopy(ct, 0, out, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) { throw new IllegalStateException("encryption failed", e); }
    }

    /** Throws IllegalArgumentException when the value was tampered with or encrypted with another master key. */
    public String decrypt(String enc) {
        if (enc == null || enc.isEmpty()) return null;
        try {
            byte[] all = Base64.getDecoder().decode(enc);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) { throw new IllegalArgumentException("stored key cannot be decrypted (tampered or master key changed)"); }
    }

    public static String hint(String plain) {
        if (plain == null || plain.isBlank()) return null;
        String p = plain.trim();
        return p.length() <= 8 ? "••••" : "••••" + p.substring(p.length() - 4);
    }
}
