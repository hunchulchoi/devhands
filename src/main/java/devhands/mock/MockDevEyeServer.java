package devhands.mock;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.SSLServerSocketFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Implicit FTPS Mock DevEye 6.4.0 Server compatible with {@code com.deveye.client.vcs.VcsClient}.
 * Usable both standalone (via {@code devhands mock-server}) and embedded in JUnit tests (port 0).
 */
public final class MockDevEyeServer implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(MockDevEyeServer.class);

  private final String host;
  private final int requestedPort;
  private final MockTlsContext tlsContext;
  private final MockVcsRepository repository;
  private final AtomicBoolean running = new AtomicBoolean(false);

  private ServerSocket serverSocket;
  private Thread acceptThread;
  private ExecutorService sessionPool;

  public MockDevEyeServer(
      String host, int port, MockSeedConfig seed, Path storageDir, MockTlsContext tlsContext) {
    this.host = (host == null || host.trim().isEmpty()) ? "127.0.0.1" : host.trim();
    this.requestedPort = port;
    this.tlsContext = tlsContext;
    this.repository = new MockVcsRepository(seed, storageDir);
  }

  public static MockDevEyeServer createDefault(int port)
      throws IOException, GeneralSecurityException {
    return new MockDevEyeServer(
        "127.0.0.1", port, MockSeedConfig.loadDefault(), null, MockTlsContext.loadDefault());
  }

  public synchronized void start() throws IOException {
    if (running.get()) {
      return;
    }
    SSLServerSocketFactory factory = tlsContext.getServerSocketFactory();
    InetAddress bindAddr = InetAddress.getByName(host);
    this.serverSocket = factory.createServerSocket(requestedPort, 50, bindAddr);
    this.sessionPool = Executors.newCachedThreadPool();
    this.running.set(true);

    this.acceptThread =
        new Thread(
            new Runnable() {
              @Override
              public void run() {
                acceptLoop(factory);
              }
            },
            "mock-deveye-accept-" + getPort());
    this.acceptThread.setDaemon(true);
    this.acceptThread.start();
    LOG.info("MockDevEyeServer started on {}:{} (Implicit FTPS)", host, getPort());
  }

  private void acceptLoop(SSLServerSocketFactory factory) {
    while (running.get()) {
      try {
        Socket client = serverSocket.accept();
        sessionPool.submit(new MockClientSession(client, host, factory, repository));
      } catch (IOException e) {
        if (running.get()) {
          LOG.warn("Accept error on MockDevEyeServer: {}", e.getMessage());
        }
      }
    }
  }

  public String getHost() {
    return host;
  }

  public int getPort() {
    return serverSocket != null ? serverSocket.getLocalPort() : requestedPort;
  }

  public boolean isRunning() {
    return running.get();
  }

  public MockVcsRepository getRepository() {
    return repository;
  }

  @Override
  public synchronized void close() {
    if (!running.compareAndSet(true, false)) {
      return;
    }
    if (serverSocket != null) {
      try {
        serverSocket.close();
      } catch (IOException ignored) {
        // ignore
      }
    }
    if (sessionPool != null) {
      sessionPool.shutdownNow();
    }
    LOG.info("MockDevEyeServer stopped");
  }
}
