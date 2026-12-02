package devhands.config;

/** Reversible XOR backend for tests only. */
final class TestCryptoBackend implements CryptoBackend {
  private static final byte KEY = 0x5A;

  @Override
  public byte[] protect(byte[] plain) {
    return xor(plain);
  }

  @Override
  public byte[] unprotect(byte[] data) {
    return xor(data);
  }

  private static byte[] xor(byte[] in) {
    byte[] out = new byte[in.length];
    for (int i = 0; i < in.length; i++) {
      out[i] = (byte) (in[i] ^ KEY);
    }
    return out;
  }
}
