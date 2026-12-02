package devhands.config;

/**
 * Chooses a {@link CryptoBackend}: Windows DPAPI when available, else AES via {@code
 * DEVHANDS_SECRET_KEY}.
 */
public final class CryptoFactories {

  private CryptoFactories() {}

  public static boolean isWindows() {
    String os = System.getProperty("os.name", "");
    return os.toLowerCase(java.util.Locale.ROOT).contains("win");
  }

  /**
   * Prefer DPAPI on Windows (CurrentUser scope). Falls back to {@link AesCryptoBackend#fromEnv()} if
   * DPAPI probe fails or not on Windows.
   */
  public static CryptoBackend bestAvailable() {
    if (isWindows()) {
      try {
        DpapiCryptoBackend dpapi = new DpapiCryptoBackend();
        dpapi.probe();
        return dpapi;
      } catch (RuntimeException e) {
        // fall through to AES
      }
    }
    return AesCryptoBackend.fromEnv();
  }
}
