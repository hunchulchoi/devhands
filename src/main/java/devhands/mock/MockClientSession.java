package devhands.mock;

import com.deveye.core.data.SCMObjectItem;
import com.deveye.core.data.SCMObjectList;
import com.deveye.core.data.SCMRepository;
import com.deveye.core.data.SCMSystemItem;
import com.deveye.core.data.SRInfo;
import com.deveye.core.data.UserInfo;
import com.deveye.core.server.exception.CommandSyntaxError;
import com.deveye.core.server.exception.UnKnownError;
import com.deveye.core.server.exception.UserLoginInvalidError;
import com.deveye.core.util.DataUtils;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import javax.net.ssl.SSLServerSocketFactory;
import org.apache.commons.codec.binary.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Handles one Implicit FTPS client connection for MockDevEyeServer. */
final class MockClientSession implements Runnable {

  private static final Logger LOG = LoggerFactory.getLogger(MockClientSession.class);
  private static final int DATA_ACCEPT_TIMEOUT_MS = 15000;

  private final Socket controlSocket;
  private final String advertisedHost;
  private final SSLServerSocketFactory tlsFactory;
  private final MockVcsRepository repository;

  private UserInfo loggedInUser;
  private boolean protectDataChannel = true;
  private ServerSocket passiveServerSocket;

  MockClientSession(
      Socket controlSocket,
      String advertisedHost,
      SSLServerSocketFactory tlsFactory,
      MockVcsRepository repository) {
    this.controlSocket = controlSocket;
    this.advertisedHost = advertisedHost;
    this.tlsFactory = tlsFactory;
    this.repository = repository;
  }

  @Override
  public void run() {
    String peer = String.valueOf(controlSocket.getRemoteSocketAddress());
    LOG.info("Client connected: {}", peer);
    try (BufferedReader reader =
            new BufferedReader(
                new InputStreamReader(controlSocket.getInputStream(), StandardCharsets.UTF_8));
        BufferedWriter writer =
            new BufferedWriter(
                new OutputStreamWriter(controlSocket.getOutputStream(), StandardCharsets.UTF_8))) {

      sendReply(writer, 220, "DevEye Mock Server Ready");

      String line;
      while ((line = reader.readLine()) != null) {
        FtpsCommandParser.ParsedCommand parsed = FtpsCommandParser.parse(line);
        String cmd = parsed.getCommand();
        if (cmd.isEmpty()) {
          continue;
        }
        if ("USER".equals(cmd)) {
          LOG.info("[{}] CMD: USER {}", peer, parsed.arg(0));
        } else {
          LOG.info("[{}] CMD: {}", peer, line);
        }

        if ("QUIT".equals(cmd) || "LOGOUT".equals(cmd)) {
          sendReply(writer, 221, "Goodbye");
          break;
        }

        try {
          handleCommand(writer, parsed);
        } catch (MockScmError err) {
          closePassiveSocket();
          LOG.info("[{}] ERR {}: {}", peer, err.getCode(), err.getMessage());
          sendReply(writer, err.getCode(), err.getMessage());
        } catch (Exception ex) {
          closePassiveSocket();
          LOG.warn("[{}] Unexpected error handling {}: {}", peer, cmd, ex.toString());
          sendReply(writer, UnKnownError.code, ex.getMessage() == null ? ex.toString() : ex.getMessage());
        }
      }
    } catch (IOException e) {
      LOG.debug("[{}] Connection closed: {}", peer, e.getMessage());
    } finally {
      closePassiveSocket();
      try {
        controlSocket.close();
      } catch (IOException ignored) {
        // ignore
      }
      LOG.info("Client disconnected: {}", peer);
    }
  }

  private void handleCommand(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String cmd = parsed.getCommand();

    switch (cmd) {
      case "USER":
        handleUser(writer, parsed);
        return;
      case "TYPE":
        sendReply(writer, 200, "Type set to " + parsed.arg(0));
        return;
      case "PBSZ":
        sendReply(writer, 200, "PBSZ " + parsed.arg(0) + " ok");
        return;
      case "PROT":
        protectDataChannel = !"C".equalsIgnoreCase(parsed.arg(0));
        sendReply(writer, 200, "PROT " + parsed.arg(0) + " ok");
        return;
      case "NOOP":
      case "READY":
        sendReply(writer, 200, "OK");
        return;
      case "PASV":
        handlePasv(writer);
        return;
      default:
        break;
    }

    requireLogin();

    switch (cmd) {
      case "RESINFO":
        handleResInfo(writer, parsed);
        break;
      case "ADDDIR":
        handleAddDir(writer, parsed);
        break;
      case "LOCK":
        handleLock(writer, parsed);
        break;
      case "UNLOCK":
        handleUnlock(writer, parsed);
        break;
      case "ADDFILE":
        handleAddFile(writer, parsed);
        break;
      case "COMMIT":
        handleCommit(writer, parsed);
        break;
      case "MYSYSLIST":
        handleMySysList(writer);
        break;
      case "MYSRLIST":
        handleMySrList(writer, parsed);
        break;
      case "REPOINFO":
        handleRepoInfo(writer);
        break;
      case "RESLIST":
        handleResList(writer, parsed);
        break;
      case "GET":
        handleGet(writer, parsed);
        break;
      default:
        throw new MockScmError(CommandSyntaxError.code, "Unsupported command: " + cmd);
    }
  }

  private void handleUser(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String loginId = parsed.arg(0);
    String password = parsed.arg(1);
    UserInfo user = repository.authenticate(loginId, password);
    this.loggedInUser = user;
    sendReply(writer, 200, toSingleLineJson(user));
  }

  private void handlePasv(BufferedWriter writer) throws IOException {
    closePassiveSocket();
    InetAddress bindAddr = InetAddress.getByName(advertisedHost);
    ServerSocket dataServer =
        protectDataChannel
            ? tlsFactory.createServerSocket(0, 5, bindAddr)
            : new ServerSocket(0, 5, bindAddr);
    dataServer.setSoTimeout(DATA_ACCEPT_TIMEOUT_MS);
    this.passiveServerSocket = dataServer;

    int port = dataServer.getLocalPort();
    byte[] ip = bindAddr.getAddress();
    int h1 = ip[0] & 0xFF;
    int h2 = ip[1] & 0xFF;
    int h3 = ip[2] & 0xFF;
    int h4 = ip[3] & 0xFF;
    int p1 = (port >> 8) & 0xFF;
    int p2 = port & 0xFF;
    sendReply(
        writer,
        227,
        String.format("Entering Passive Mode (%d,%d,%d,%d,%d,%d)", h1, h2, h3, h4, p1, p2));
  }

  private void handleResInfo(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String repoId = requireArg(parsed, 0, "repoId");
    String vcsPath = requireArg(parsed, 1, "vcsPath");
    SCMObjectItem item = repository.getObject(repoId, vcsPath);
    sendReply(writer, 200, toSingleLineJson(item));
  }

  private void handleAddDir(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String repoId = requireArg(parsed, 0, "repoId");
    String vcsPath = requireArg(parsed, 1, "vcsPath");
    SCMObjectItem item = repository.addDir(repoId, vcsPath, loggedInUser);
    sendReply(writer, 200, toSingleLineJson(item));
  }

  private void handleLock(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String repoId = requireArg(parsed, 0, "repoId");
    String vcsPath = requireArg(parsed, 1, "vcsPath");
    String srid = parsed.arg(2);
    SCMObjectItem item = repository.lock(repoId, vcsPath, srid, loggedInUser);
    sendReply(writer, 200, toSingleLineJson(item));
  }

  private void handleUnlock(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String repoId = requireArg(parsed, 0, "repoId");
    String vcsPath = requireArg(parsed, 1, "vcsPath");
    SCMObjectItem item = repository.unlock(repoId, vcsPath, loggedInUser);
    sendReply(writer, 200, toSingleLineJson(item));
  }

  private void handleAddFile(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String repoId = requireArg(parsed, 0, "repoId");
    String vcsPath = requireArg(parsed, 1, "vcsPath");
    String srid = parsed.arg(2);
    String crc32 = parsed.arg(3);
    String comment = decodeBase64Comment(parsed.arg(4));

    repository.validateCanAddFile(repoId, vcsPath);
    byte[] payload = receiveDataChannelBytes(writer);
    SCMObjectItem item =
        repository.addFile(repoId, vcsPath, srid, crc32, comment, payload, loggedInUser);
    sendReply(writer, 226, toSingleLineJson(item));
  }

  private void handleCommit(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String repoId = requireArg(parsed, 0, "repoId");
    String vcsPath = requireArg(parsed, 1, "vcsPath");
    String srid = parsed.arg(2);
    String crc32 = parsed.arg(3);
    String comment = decodeBase64Comment(parsed.arg(4));

    repository.validateCanCommit(repoId, vcsPath, loggedInUser);
    byte[] payload = receiveDataChannelBytes(writer);
    SCMObjectItem item =
        repository.commit(repoId, vcsPath, srid, crc32, comment, payload, loggedInUser);
    sendReply(writer, 226, toSingleLineJson(item));
  }

  private void handleMySysList(BufferedWriter writer) throws Exception {
    ArrayList<SCMSystemItem> systems = repository.listSystems();
    byte[] jsonBytes = DataUtils.objectToJson(systems).getBytes(StandardCharsets.UTF_8);
    sendDataChannelBytes(writer, jsonBytes);
    sendReply(writer, 226, "OK");
  }

  private void handleMySrList(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String systemId = parsed.arg(0);
    ArrayList<SRInfo> srs = repository.listSrs(systemId, loggedInUser);
    byte[] jsonBytes = DataUtils.objectToJson(srs).getBytes(StandardCharsets.UTF_8);
    sendDataChannelBytes(writer, jsonBytes);
    sendReply(writer, 226, "OK");
  }

  private void handleRepoInfo(BufferedWriter writer) throws Exception {
    SCMRepository repo = repository.getRepository();
    sendReply(writer, 200, toSingleLineJson(repo));
  }

  private void handleResList(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String repoId = requireArg(parsed, 0, "repoId");
    String vcsPath = parsed.arg(1).isEmpty() ? "/" : parsed.arg(1);
    boolean recursive = "T".equalsIgnoreCase(parsed.arg(2)) || "true".equalsIgnoreCase(parsed.arg(2));
    SCMObjectList list = repository.listObjects(repoId, vcsPath, recursive);
    byte[] jsonBytes = DataUtils.objectToJson(list).getBytes(StandardCharsets.UTF_8);
    sendDataChannelBytes(writer, jsonBytes);
    sendReply(writer, 226, "OK");
  }

  private void handleGet(BufferedWriter writer, FtpsCommandParser.ParsedCommand parsed)
      throws Exception {
    String repoId = requireArg(parsed, 0, "repoId");
    String vcsPath = requireArg(parsed, 1, "vcsPath");
    byte[] content = repository.getFileBytes(repoId, vcsPath);
    sendDataChannelBytes(writer, content);
    sendReply(writer, 226, "OK");
  }

  private byte[] receiveDataChannelBytes(BufferedWriter writer) throws IOException, MockScmError {
    ServerSocket dataServer = requirePassiveSocket();
    sendReply(writer, 150, "Opening data connection");
    try (Socket dataSocket = dataServer.accept();
        InputStream in = dataSocket.getInputStream()) {
      ByteArrayOutputStream baos = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) >= 0) {
        baos.write(buf, 0, n);
      }
      return baos.toByteArray();
    } finally {
      closePassiveSocket();
    }
  }

  private void sendDataChannelBytes(BufferedWriter writer, byte[] payload)
      throws IOException, MockScmError {
    ServerSocket dataServer = requirePassiveSocket();
    sendReply(writer, 150, "Opening data connection");
    try (Socket dataSocket = dataServer.accept();
        OutputStream out = dataSocket.getOutputStream()) {
      out.write(payload);
      out.flush();
    } finally {
      closePassiveSocket();
    }
  }

  private ServerSocket requirePassiveSocket() throws MockScmError {
    if (passiveServerSocket == null || passiveServerSocket.isClosed()) {
      throw new MockScmError(CommandSyntaxError.code, "PASV required before data transfer");
    }
    return passiveServerSocket;
  }

  private void closePassiveSocket() {
    if (passiveServerSocket != null) {
      try {
        passiveServerSocket.close();
      } catch (IOException ignored) {
        // ignore
      }
      passiveServerSocket = null;
    }
  }

  private void requireLogin() throws MockScmError {
    if (loggedInUser == null) {
      throw new MockScmError(UserLoginInvalidError.code, "Not logged in");
    }
  }

  private static String requireArg(FtpsCommandParser.ParsedCommand parsed, int idx, String name)
      throws MockScmError {
    String val = parsed.arg(idx);
    if (val.isEmpty()) {
      throw new MockScmError(CommandSyntaxError.code, "Missing required argument: " + name);
    }
    return val;
  }

  private static String decodeBase64Comment(String encoded) {
    if (encoded == null || encoded.isEmpty()) {
      return "";
    }
    byte[] decoded = Base64.decodeBase64(encoded);
    return new String(decoded, StandardCharsets.UTF_8);
  }

  private static String toSingleLineJson(Object obj) throws Exception {
    String json = DataUtils.objectToJson(obj);
    return json == null ? "" : json.replace('\r', ' ').replace('\n', ' ');
  }

  private static void sendReply(BufferedWriter writer, int code, String message) throws IOException {
    String safeMsg = message == null ? "" : message.replace('\r', ' ').replace('\n', ' ');
    writer.write(code + " " + safeMsg + "\r\n");
    writer.flush();
  }
}
