package devhands.config;

/** Reversible protection of secret bytes (Windows DPAPI in production, AES fallback elsewhere). */
public interface CryptoBackend {
  byte[] protect(byte[] plain);

  byte[] unprotect(byte[] protectedData);
}
