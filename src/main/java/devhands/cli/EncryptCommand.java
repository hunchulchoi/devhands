package devhands.cli;

import devhands.config.AesCryptoBackend;
import devhands.config.SecretCrypto;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

@Command(
    name = "encrypt",
    mixinStandardHelpOptions = true,
    description = "Encrypt plain text to ENC(...) using DEVHANDS_SECRET_KEY.")
public class EncryptCommand implements Callable<Integer> {

  @Parameters(arity = "0..1", index = "0", description = "Plain text (else one stdin line)")
  String plain;

  private SecretCrypto crypto;
  private PrintStream out = System.out;
  private PrintStream err = System.err;
  private InputStream in = System.in;

  EncryptCommand setCrypto(SecretCrypto crypto) {
    this.crypto = crypto;
    return this;
  }

  EncryptCommand setStreams(PrintStream out, PrintStream err, InputStream in) {
    this.out = out;
    this.err = err;
    this.in = in;
    return this;
  }

  @Override
  public Integer call() {
    try {
      String value = EncIo.readArgOrStdin(plain, in);
      if (value == null) {
        err.println("Missing plain text (arg or stdin)");
        return ApplyCommand.EXIT_USAGE;
      }
      SecretCrypto c = crypto != null ? crypto : new SecretCrypto(AesCryptoBackend.fromEnv());
      out.println(c.encrypt(value));
      return ApplyCommand.EXIT_OK;
    } catch (IllegalStateException e) {
      err.println(e.getMessage());
      return ApplyCommand.EXIT_USAGE;
    } catch (Exception e) {
      err.println("ERROR: " + e.getMessage());
      return ApplyCommand.EXIT_FAIL;
    }
  }
}
