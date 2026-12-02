package devhands.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class DpapiCryptoBackendTest {

  /** Fake DPAPI: Protect = "P|"+b64(plain), Unprotect reverses. Scripts inspected. */
  static final class FakePs implements DpapiCryptoBackend.PsRunner {
    final List<String> scripts = new ArrayList<String>();
    boolean fail;

    @Override
    public String run(String script) throws IOException {
      scripts.add(script);
      if (fail) {
        throw new IOException("ps fail");
      }
      if (script.contains("::Protect(")) {
        String b64 = extractFromBase64Call(script);
        byte[] plain = Base64.getDecoder().decode(b64);
        // return base64 of marker|plain
        byte[] tagged = ("P|" + new String(plain, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
        return Base64.getEncoder().encodeToString(tagged);
      }
      if (script.contains("::Unprotect(")) {
        String b64 = extractFromBase64Call(script);
        byte[] tagged = Base64.getDecoder().decode(b64);
        String s = new String(tagged, StandardCharsets.UTF_8);
        assertTrue(s.startsWith("P|"), "expected fake protect tag");
        byte[] plain = s.substring(2).getBytes(StandardCharsets.UTF_8);
        return Base64.getEncoder().encodeToString(plain);
      }
      throw new IOException("unknown script");
    }

    private static String extractFromBase64Call(String script) {
      int i = script.indexOf("FromBase64String('");
      int j = script.indexOf("')", i);
      return script.substring(i + "FromBase64String('".length(), j);
    }
  }

  @Test
  void roundTripViaInjectedRunner() {
    FakePs ps = new FakePs();
    DpapiCryptoBackend b = new DpapiCryptoBackend(ps);
    byte[] plain = "한글secret".getBytes(StandardCharsets.UTF_8);
    byte[] protectedBytes = b.protect(plain);
    assertTrue(new String(protectedBytes, StandardCharsets.UTF_8).startsWith("P|"));
    assertArrayEquals(plain, b.unprotect(protectedBytes));
    assertEquals(2, ps.scripts.size());
    assertTrue(ps.scripts.get(0).contains("ProtectedData]::Protect"));
    assertTrue(ps.scripts.get(1).contains("ProtectedData]::Unprotect"));
  }

  @Test
  void probeSucceedsWithFake() {
    new DpapiCryptoBackend(new FakePs()).probe();
  }

  @Test
  void protectPropagatesRunnerFailure() {
    FakePs ps = new FakePs();
    ps.fail = true;
    assertThrows(IllegalStateException.class, () -> new DpapiCryptoBackend(ps).protect(new byte[] {1}));
  }

  @Test
  void unprotectEmptyRejected() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new DpapiCryptoBackend(new FakePs()).unprotect(new byte[0]));
  }

  @Test
  void secretCryptoRoundTrip() {
    SecretCrypto c = new SecretCrypto(new DpapiCryptoBackend(new FakePs()));
    String enc = c.encrypt("pw");
    assertTrue(enc.startsWith("ENC("));
    assertEquals("pw", c.decrypt(enc));
  }
}
