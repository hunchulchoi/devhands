package devhands.cli;

import devhands.config.AesCryptoBackend;
import devhands.config.SecretCrypto;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

@Command(
    name = "decrypt",
    mixinStandardHelpOptions = true,
    description = "Decrypt ENC(...) using DEVHANDS_SECRET_KEY.")
public class DecryptCommand implements Callable<Integer> {

  @Parameters(arity = "0..1", index = "0", description = "ENC(...) value (else one stdin line)")
  String value;

  private SecretCrypto crypto;
  private PrintStream out = System.out;
  private PrintStream err = System.err;
  private InputStream in = System.in;

  DecryptCommand setCrypto(SecretCrypto crypto) {
    this.crypto = crypto;
    return this;
  }

  DecryptCommand setStreams(PrintStream out, PrintStream err, InputStream in) {
    this.out = out;
    this.err = err;
    this.in = in;
    return this;
  }

  @Override
  public Integer call() {
    try {
      String enc = EncIo.readArgOrStdin(value, in);
      if (enc == null) {
        err.println("Missing ENC(...) value (arg or stdin)");
        return ApplyCommand.EXIT_USAGE;
      }
      if (!SecretCrypto.isEncrypted(enc)) {
        err.println("Value must look like ENC(...)");
        return ApplyCommand.EXIT_USAGE;
      }
      SecretCrypto c = crypto != null ? crypto : new SecretCrypto(AesCryptoBackend.fromEnv());
      out.println(c.decrypt(enc));
      return ApplyCommand.EXIT_OK;
    } catch (IllegalStateException e) {
      err.println(e.getMessage());
      return ApplyCommand.EXIT_USAGE;
    } catch (IllegalArgumentException e) {
      err.println("ERROR: " + e.getMessage());
      return ApplyCommand.EXIT_FAIL;
    } catch (Exception e) {
      err.println("ERROR: " + e.getMessage());
      return ApplyCommand.EXIT_FAIL;
    }
  }
}
