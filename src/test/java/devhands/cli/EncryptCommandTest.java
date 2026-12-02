package devhands.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.config.AesCryptoBackend;
import devhands.config.SecretCrypto;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class EncryptCommandTest {

  @Test
  void encryptValuePrintsEncPayload() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    EncryptCommand cmd = new EncryptCommand();
    cmd.backendFactory =
        new java.util.function.Supplier<devhands.config.CryptoBackend>() {
          @Override
          public devhands.config.CryptoBackend get() {
            return new AesCryptoBackend("test-key-for-encrypt-cmd");
          }
        };
    cmd.setStreams(new PrintStream(out, true, "UTF-8"), new PrintStream(err, true, "UTF-8"));
    CommandLine cl = new CommandLine(cmd);
    cl.setErr(new java.io.PrintWriter(err, true));
    int code = cl.execute("--value", "secretpw");
    assertEquals(0, code);
    String printed = new String(out.toByteArray(), StandardCharsets.UTF_8).trim();
    assertTrue(printed.startsWith("ENC(") && printed.endsWith(")"));
    SecretCrypto c = new SecretCrypto(new AesCryptoBackend("test-key-for-encrypt-cmd"));
    assertEquals("secretpw", c.decrypt(printed));
  }

  @Test
  void missingValueIsUsageError() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    EncryptCommand cmd = new EncryptCommand();
    cmd.backendFactory =
        new java.util.function.Supplier<devhands.config.CryptoBackend>() {
          @Override
          public devhands.config.CryptoBackend get() {
            return new AesCryptoBackend("k");
          }
        };
    cmd.setStreams(new PrintStream(out, true, "UTF-8"), new PrintStream(err, true, "UTF-8"));
    CommandLine cl = new CommandLine(cmd);
    cl.setErr(new java.io.PrintWriter(err, true));
    int code = cl.execute();
    assertEquals(ApplyCommand.EXIT_USAGE, code);
  }
}
