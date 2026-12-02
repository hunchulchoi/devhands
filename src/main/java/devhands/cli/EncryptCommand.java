package devhands.cli;

import devhands.config.CryptoBackend;
import devhands.config.CryptoFactories;
import devhands.config.SecretCrypto;
import java.io.PrintStream;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(
    name = "encrypt",
    mixinStandardHelpOptions = true,
    description =
        "Encrypt a plaintext secret to ENC(...) for devhands.properties (DPAPI on Windows, else AES via DEVHANDS_SECRET_KEY).")
public class EncryptCommand implements Callable<Integer> {

  @Option(
      names = {"-v", "--value"},
      description = "Plaintext to encrypt (required). Avoid shell history; prefer interactive prompt on shared hosts.")
  String value;

  /** Test seam. */
  volatile java.util.function.Supplier<CryptoBackend> backendFactory = CryptoFactories::bestAvailable;

  private PrintStream out = System.out;
  private PrintStream err = System.err;

  EncryptCommand setStreams(PrintStream out, PrintStream err) {
    this.out = out;
    this.err = err;
    return this;
  }

  @Override
  public Integer call() {
    if (value == null) {
      err.println("Missing required option: --value");
      return ApplyCommand.EXIT_USAGE;
    }
    try {
      SecretCrypto crypto = new SecretCrypto(backendFactory.get());
      out.println(crypto.encrypt(value));
      return ApplyCommand.EXIT_OK;
    } catch (RuntimeException e) {
      err.println("ERROR: " + e.getMessage());
      return ApplyCommand.EXIT_FAIL;
    }
  }
}
