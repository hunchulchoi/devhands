package devhands.gui;

import devhands.config.CryptoBackend;

/** Used when no key is available: ENC(...) values fail (health reports WARN), plain values pass. */
final class UnavailableCryptoBackend implements CryptoBackend {
  private final String reason;

  UnavailableCryptoBackend(String reason) {
    this.reason = reason;
  }

  @Override
  public byte[] protect(byte[] plain) {
    throw new IllegalStateException(reason);
  }

  @Override
  public byte[] unprotect(byte[] protectedData) {
    throw new IllegalStateException(reason);
  }
}
