package devhands.config;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-GCM backend, key = SHA-256(secret). Secret from env {@code DEVHANDS_SECRET_KEY}.
 *
 * <p>TODO (follow-up): Windows DPAPI backend (JNI/JNA); this AES backend is the non-Windows fallback.
 */
public final class AesCryptoBackend implements CryptoBackend {
  public static final String ENV_KEY = "DEVHANDS_SECRET_KEY";
  private static final int IV_LEN = 12;
  private static final int TAG_BITS = 128;

  private final SecretKeySpec key;
  private final SecureRandom random = new SecureRandom();

  public AesCryptoBackend(String secret) {
    if (secret == null || secret.isEmpty()) {
      throw new IllegalArgumentException("Secret key is empty");
    }
    try {
      byte[] k = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
      this.key = new SecretKeySpec(k, "AES");
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  /** @throws IllegalStateException if DEVHANDS_SECRET_KEY is not set */
  public static AesCryptoBackend fromEnv() {
    String s = System.getenv(ENV_KEY);
    if (s == null || s.isEmpty()) {
      throw new IllegalStateException("Env " + ENV_KEY + " not set (DPAPI backend not implemented yet)");
    }
    return new AesCryptoBackend(s);
  }

  @Override
  public byte[] protect(byte[] plain) {
    try {
      byte[] iv = new byte[IV_LEN];
      random.nextBytes(iv);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      byte[] ct = c.doFinal(plain);
      byte[] out = new byte[IV_LEN + ct.length];
      System.arraycopy(iv, 0, out, 0, IV_LEN);
      System.arraycopy(ct, 0, out, IV_LEN, ct.length);
      return out;
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("encrypt failed", e);
    }
  }

  @Override
  public byte[] unprotect(byte[] data) {
    if (data == null || data.length <= IV_LEN) {
      throw new IllegalArgumentException("Invalid encrypted payload");
    }
    try {
      byte[] iv = Arrays.copyOfRange(data, 0, IV_LEN);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
      return c.doFinal(data, IV_LEN, data.length - IV_LEN);
    } catch (GeneralSecurityException e) {
      throw new IllegalArgumentException("decrypt failed", e);
    }
  }
}
