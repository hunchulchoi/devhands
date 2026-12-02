package devhands.mock;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocketFactory;

/** Loads the self-signed PKCS12 keystore for Implicit FTPS control and data sockets. */
public final class MockTlsContext {

  public static final String DEFAULT_KEYSTORE_RESOURCE = "/devhands/mock/mock-deveye.p12";
  public static final String DEFAULT_KEYSTORE_PASSWORD = "changeit";

  private final SSLContext sslContext;

  private MockTlsContext(SSLContext sslContext) {
    this.sslContext = sslContext;
  }

  public static MockTlsContext loadDefault() throws IOException, GeneralSecurityException {
    try (InputStream in = MockTlsContext.class.getResourceAsStream(DEFAULT_KEYSTORE_RESOURCE)) {
      if (in == null) {
        throw new IOException("Bundled keystore resource not found: " + DEFAULT_KEYSTORE_RESOURCE);
      }
      return loadFromStream(in, "PKCS12", DEFAULT_KEYSTORE_PASSWORD);
    }
  }

  public static MockTlsContext load(Path keystorePath, String password)
      throws IOException, GeneralSecurityException {
    String type =
        keystorePath.getFileName().toString().toLowerCase().endsWith(".jks") ? "JKS" : "PKCS12";
    try (InputStream in = Files.newInputStream(keystorePath)) {
      return loadFromStream(in, type, password == null ? "" : password);
    }
  }

  private static MockTlsContext loadFromStream(InputStream in, String storeType, String password)
      throws IOException, GeneralSecurityException {
    char[] passChars = password.toCharArray();
    KeyStore keyStore = KeyStore.getInstance(storeType);
    keyStore.load(in, passChars);

    KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    kmf.init(keyStore, passChars);

    SSLContext ctx = SSLContext.getInstance("TLS");
    ctx.init(kmf.getKeyManagers(), null, null);
    return new MockTlsContext(ctx);
  }

  public SSLServerSocketFactory getServerSocketFactory() {
    return sslContext.getServerSocketFactory();
  }
}
