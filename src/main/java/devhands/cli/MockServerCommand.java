package devhands.cli;

import devhands.mock.MockDevEyeServer;
import devhands.mock.MockSeedConfig;
import devhands.mock.MockTlsContext;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(
    name = "mock-server",
    mixinStandardHelpOptions = true,
    description = "Start an Implicit FTPS Mock DevEye 6.4.0 server for local/E2E testing.")
public class MockServerCommand implements Callable<Integer> {

  @Option(
      names = {"--host"},
      defaultValue = "127.0.0.1",
      description = "Bind host address (default: ${DEFAULT-VALUE}).")
  private String host;

  @Option(
      names = {"--port"},
      defaultValue = "5231",
      description = "Bind port (default: ${DEFAULT-VALUE}).")
  private int port;

  @Option(
      names = {"--seed"},
      description = "Path to JSON seed config file (optional; uses bundled GEPS seed if omitted).")
  private Path seedFile;

  @Option(
      names = {"--storage-dir"},
      description = "Optional local directory to persist uploaded/committed file bytes.")
  private Path storageDir;

  @Option(
      names = {"--keystore"},
      description = "Optional custom PKCS12/JKS keystore file.")
  private Path keystoreFile;

  @Option(
      names = {"--keystore-password"},
      defaultValue = MockTlsContext.DEFAULT_KEYSTORE_PASSWORD,
      description = "Keystore password (default: ${DEFAULT-VALUE}).")
  private String keystorePassword;

  @Override
  public Integer call() throws Exception {
    MockSeedConfig seed =
        seedFile != null ? MockSeedConfig.load(seedFile) : MockSeedConfig.loadDefault();
    MockTlsContext tls =
        keystoreFile != null
            ? MockTlsContext.load(keystoreFile, keystorePassword)
            : MockTlsContext.loadDefault();

    final MockDevEyeServer server = new MockDevEyeServer(host, port, seed, storageDir, tls);
    final CountDownLatch stopLatch = new CountDownLatch(1);

    Runtime.getRuntime()
        .addShutdownHook(
            new Thread(
                new Runnable() {
                  @Override
                  public void run() {
                    server.close();
                    stopLatch.countDown();
                  }
                },
                "mock-deveye-shutdown"));

    server.start();
    System.out.printf(
        "Mock DevEye server listening on %s:%d (Implicit FTPS)%n",
        server.getHost(), server.getPort());
    System.out.printf(
        "  Users: %d | Repositories: %d | Systems: %d | SRs: %d | Initial files: %d%n",
        seed.getUsers().size(),
        seed.getRepositories().size(),
        seed.getSystems().size(),
        seed.getSrs().size(),
        seed.getFiles().size());
    if (storageDir != null) {
      System.out.printf("  Storage dir: %s%n", storageDir.toAbsolutePath().normalize());
    }
    System.out.println("Press Ctrl+C to stop.");

    try {
      stopLatch.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      server.close();
    }
    return 0;
  }
}
