package devhands.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SecretCryptoTest {
  @Test
  void roundTripWithTestBackend() {
    SecretCrypto c = new SecretCrypto(new TestCryptoBackend());
    String enc = c.encrypt("p@ss한글");
    assertTrue(enc.startsWith("ENC(") && enc.endsWith(")"));
    assertFalse(enc.contains("p@ss"));
    assertEquals("p@ss한글", c.decrypt(enc));
  }

  @Test
  void plainPassesThroughAndNullStaysNull() {
    SecretCrypto c = new SecretCrypto(new TestCryptoBackend());
    assertEquals("plain", c.decrypt("plain"));
    assertNull(c.decrypt(null));
    assertFalse(SecretCrypto.isEncrypted("plain"));
    assertTrue(SecretCrypto.isEncrypted("ENC(abc)"));
  }

  @Test
  void aesRoundTripAndWrongKeyFails() {
    SecretCrypto a = new SecretCrypto(new AesCryptoBackend("fixed-test-key"));
    String e1 = a.encrypt("secret");
    assertNotEquals(e1, a.encrypt("secret")); // random IV
    assertEquals("secret", a.decrypt(e1));
    SecretCrypto b = new SecretCrypto(new AesCryptoBackend("other-key"));
    assertThrows(IllegalArgumentException.class, () -> b.decrypt(e1));
  }

  @Test
  void badBase64Throws() {
    SecretCrypto c = new SecretCrypto(new TestCryptoBackend());
    assertThrows(IllegalArgumentException.class, () -> c.decrypt("ENC(!!!)"));
  }
}
