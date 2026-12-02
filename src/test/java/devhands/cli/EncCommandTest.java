package devhands.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.config.AesCryptoBackend;
import devhands.config.SecretCrypto;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class EncCommandTest {

  private SecretCrypto crypto;
  private ByteArrayOutputStream outBuf;
  private ByteArrayOutputStream errBuf;

  @BeforeEach
  void setUp() {
    crypto = new SecretCrypto(new AesCryptoBackend("fixed-test-key"));
    outBuf = new ByteArrayOutputStream();
    errBuf = new ByteArrayOutputStream();
  }

  private PrintStream utfOut() throws Exception {
    return new PrintStream(outBuf, true, "UTF-8");
  }

  private PrintStream utfErr() throws Exception {
    return new PrintStream(errBuf, true, "UTF-8");
  }

  private int encrypt(String positional, String stdin) throws Exception {
    EncryptCommand cmd =
        new EncryptCommand()
            .setCrypto(crypto)
            .setStreams(
                utfOut(),
                utfErr(),
                stdin == null
                    ? new ByteArrayInputStream(new byte[0])
                    : new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8)));
    CommandLine cl = new CommandLine(cmd);
    cl.setErr(new java.io.PrintWriter(errBuf, true));
    if (positional == null) {
      return cl.execute();
    }
    return cl.execute(positional);
  }

  private int decrypt(String positional, String stdin) throws Exception {
    DecryptCommand cmd =
        new DecryptCommand()
            .setCrypto(crypto)
            .setStreams(
                utfOut(),
                utfErr(),
                stdin == null
                    ? new ByteArrayInputStream(new byte[0])
                    : new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8)));
    CommandLine cl = new CommandLine(cmd);
    cl.setErr(new java.io.PrintWriter(errBuf, true));
    if (positional == null) {
      return cl.execute();
    }
    return cl.execute(positional);
  }

  private String out() {
    return new String(outBuf.toByteArray(), StandardCharsets.UTF_8);
  }

  @Test
  void encryptPositionalRoundTripDecrypt() throws Exception {
    // ASCII only here; Unicode covered in SecretCryptoTest (avoid Windows source encoding).
    assertEquals(ApplyCommand.EXIT_OK, encrypt("p@ss-secret", null));
    String enc = out().trim();
    assertTrue(enc.startsWith("ENC(") && enc.endsWith(")"));
    outBuf.reset();
    assertEquals(ApplyCommand.EXIT_OK, decrypt(enc, null));
    assertEquals("p@ss-secret", out().trim());
  }

  @Test
  void encryptFromStdin() throws Exception {
    assertEquals(ApplyCommand.EXIT_OK, encrypt(null, "secret-line\n"));
    String enc = out().trim();
    assertTrue(SecretCrypto.isEncrypted(enc));
    outBuf.reset();
    assertEquals(ApplyCommand.EXIT_OK, decrypt(null, enc + "\n"));
    assertEquals("secret-line", out().trim());
  }

  @Test
  void emptyStdinIsUsage() throws Exception {
    assertEquals(ApplyCommand.EXIT_USAGE, encrypt(null, null));
    assertEquals(ApplyCommand.EXIT_USAGE, decrypt(null, ""));
  }

  @Test
  void decryptNotEncIsUsage() throws Exception {
    assertEquals(ApplyCommand.EXIT_USAGE, decrypt("plain-not-enc", null));
  }

  @Test
  void decryptBadPayloadIsFail() throws Exception {
    assertEquals(ApplyCommand.EXIT_FAIL, decrypt("ENC(!!!)", null));
  }
}
