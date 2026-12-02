package devhands.config;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Wraps secrets as {@code ENC(base64payload)}; plain values pass through on decrypt. */
public final class SecretCrypto {
  private static final String PREFIX = "ENC(";
  private static final String SUFFIX = ")";

  private final CryptoBackend backend;

  public SecretCrypto(CryptoBackend backend) {
    if (backend == null) {
      throw new IllegalArgumentException("backend null");
    }
    this.backend = backend;
  }

  public static boolean isEncrypted(String value) {
    return value != null && value.startsWith(PREFIX) && value.endsWith(SUFFIX) && value.length() >= PREFIX.length() + 1;
  }

  public String encrypt(String plain) {
    byte[] p = backend.protect((plain == null ? "" : plain).getBytes(StandardCharsets.UTF_8));
    return PREFIX + Base64.getEncoder().encodeToString(p) + SUFFIX;
  }

  /** ENC(...) is decrypted; anything else returned as-is (null stays null). */
  public String decrypt(String value) {
    if (value == null || !isEncrypted(value)) {
      return value;
    }
    String b64 = value.substring(PREFIX.length(), value.length() - SUFFIX.length());
    byte[] data;
    try {
      data = Base64.getDecoder().decode(b64);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("Invalid ENC base64 payload", e);
    }
    return new String(backend.unprotect(data), StandardCharsets.UTF_8);
  }
}
