package devhands.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.model.ProjectConfig;
import devhands.model.ProjectConfig.Mapping;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DialogSettingsReaderTest {

  @TempDir Path tempDir;

  private Path installFixtureWorkspace() throws Exception {
    URL resource = getClass().getResource("/fixtures/dialog_settings.xml");
    assertNotNull(resource, "dialog_settings.xml fixture must exist on test classpath");
    Path ws = tempDir.resolve("eclipse-ws");
    Path target =
        ws.resolve(Paths.get(".metadata", ".plugins", "com.deveye.plugin", "dialog_settings.xml"));
    Files.createDirectories(target.getParent());
    Files.copy(Paths.get(resource.toURI()), target, StandardCopyOption.REPLACE_EXISTING);
    return ws;
  }

  private Path writeWorkspaceXml(String dirName, String xmlContent) throws IOException {
    Path ws = tempDir.resolve(dirName);
    Path target =
        ws.resolve(Paths.get(".metadata", ".plugins", "com.deveye.plugin", "dialog_settings.xml"));
    Files.createDirectories(target.getParent());
    Files.write(target, xmlContent.getBytes(StandardCharsets.UTF_8));
    return ws;
  }

  @Test
  void loadsTwpSectionWithMappings() throws Exception {
    Path ws = installFixtureWorkspace();

    ProjectConfig cfg = DialogSettingsReader.load(ws, "twp");

    assertEquals("twp", cfg.getProjectName());
    assertEquals("deveye.geps.local", cfg.getServer());
    assertEquals(5230, cfg.getPort());
    assertEquals("dev01", cfg.getLoginId());
    assertEquals("REPO_TWP", cfg.getRepositoryId());
    assertEquals("/twp/trunk", cfg.getRemoteMountPoint());
    assertEquals("/src", cfg.getLocalMountPoint());

    List<Mapping> mappings = cfg.getMappings();
    assertEquals(2, mappings.size());
    assertEquals(new Mapping("/src/main/java", "/twp/trunk/src/main/java", true), mappings.get(0));
    assertTrue(mappings.get(0).isRecursive());
    assertEquals(
        new Mapping("/src/main/resources", "/twp/trunk/src/main/resources", false),
        mappings.get(1));
    assertFalse(mappings.get(1).isRecursive());
  }

  @Test
  void loadsTwpadmWithDefaultLocalMountPointAndEmptyMappings() throws Exception {
    Path ws = installFixtureWorkspace();

    ProjectConfig cfg = DialogSettingsReader.load(ws, "twpadm");

    assertEquals("twpadm", cfg.getProjectName());
    assertEquals("deveye.geps.local", cfg.getServer());
    assertEquals(5231, cfg.getPort());
    assertEquals("adm01", cfg.getLoginId());
    assertEquals("REPO_TWPADM", cfg.getRepositoryId());
    assertEquals("/twpadm/trunk", cfg.getRemoteMountPoint());
    assertEquals("", cfg.getLocalMountPoint());
    assertTrue(cfg.getMappings().isEmpty());
  }

  @Test
  void missingProjectThrowsIllegalArgumentException() throws Exception {
    Path ws = installFixtureWorkspace();

    IllegalArgumentException ex =
        assertThrows(
            IllegalArgumentException.class, () -> DialogSettingsReader.load(ws, "missing-proj"));
    assertTrue(ex.getMessage().contains("missing-proj"));
  }

  @Test
  void supportsMapSectionAliasAndDefaultRecursiveTrue() throws Exception {
    String xml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<section name=\"Workbench\">\n"
            + "  <section name=\"twp\">\n"
            + "    <item key=\"server\" value=\"10.0.0.5\"/>\n"
            + "    <item key=\"port\" value=\"5230\"/>\n"
            + "    <item key=\"loginID\" value=\"user1\"/>\n"
            + "    <item key=\"repositoryID\" value=\"R1\"/>\n"
            + "    <item key=\"remoteMountPoint\" value=\"/remote\"/>\n"
            + "    <section name=\"map\">\n"
            + "      <section name=\"0\">\n"
            + "        <item key=\"local\" value=\"/a\"/>\n"
            + "        <item key=\"remote\" value=\"/remote/a\"/>\n"
            + "      </section>\n"
            + "    </section>\n"
            + "  </section>\n"
            + "</section>\n";
    Path ws = writeWorkspaceXml("ws-map", xml);

    ProjectConfig cfg = DialogSettingsReader.load(ws, "twp");

    assertEquals(1, cfg.getMappings().size());
    Mapping m = cfg.getMappings().get(0);
    assertEquals("/a", m.getLocal());
    assertEquals("/remote/a", m.getRemote());
    assertTrue(m.isRecursive());
  }

  @Test
  void supportsDirectMapItemsAndRejectsIncompleteMapping() throws Exception {
    String directMapXml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<section name=\"Workbench\">\n"
            + "  <section name=\"twp\">\n"
            + "    <item key=\"server\" value=\"10.0.0.5\"/>\n"
            + "    <item key=\"port\" value=\"5230\"/>\n"
            + "    <item key=\"loginID\" value=\"user1\"/>\n"
            + "    <item key=\"repositoryID\" value=\"R1\"/>\n"
            + "    <item key=\"remoteMountPoint\" value=\"/remote\"/>\n"
            + "    <section name=\"map\">\n"
            + "      <item key=\"local\" value=\"/direct\"/>\n"
            + "      <item key=\"remote\" value=\"/remote/direct\"/>\n"
            + "      <item key=\"recursive\" value=\"false\"/>\n"
            + "    </section>\n"
            + "  </section>\n"
            + "</section>\n";
    Path wsDirect = writeWorkspaceXml("ws-direct-map", directMapXml);
    ProjectConfig cfg = DialogSettingsReader.load(wsDirect, "twp");
    assertEquals(1, cfg.getMappings().size());
    assertEquals(new Mapping("/direct", "/remote/direct", false), cfg.getMappings().get(0));

    String incompleteMapXml =
        directMapXml.replace("<item key=\"remote\" value=\"/remote/direct\"/>\n", "");
    Path wsIncomplete = writeWorkspaceXml("ws-incomplete-map", incompleteMapXml);
    assertThrows(
        IllegalArgumentException.class, () -> DialogSettingsReader.load(wsIncomplete, "twp"));
  }

  @Test
  void malformedXmlThrowsIllegalArgumentException() throws Exception {
    Path ws = writeWorkspaceXml("ws-malformed", "<section name=\"Workbench\"><unclosed>");
    assertThrows(IllegalArgumentException.class, () -> DialogSettingsReader.load(ws, "twp"));
  }

  @Test
  void missingRequiredKeyThrowsIllegalArgumentException() throws Exception {
    String xml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<section name=\"Workbench\">\n"
            + "  <section name=\"twp\">\n"
            + "    <item key=\"server\" value=\"10.0.0.5\"/>\n"
            + "    <item key=\"port\" value=\"5230\"/>\n"
            + "    <item key=\"loginID\" value=\"user1\"/>\n"
            + "    <item key=\"remoteMountPoint\" value=\"/remote\"/>\n"
            + "  </section>\n"
            + "</section>\n";
    Path ws = writeWorkspaceXml("ws-missing-key", xml);

    IllegalArgumentException ex =
        assertThrows(IllegalArgumentException.class, () -> DialogSettingsReader.load(ws, "twp"));
    assertTrue(ex.getMessage().contains("repositoryID"));
  }

  @Test
  void invalidPortThrowsIllegalArgumentException() throws Exception {
    String nonNumericXml =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<section name=\"Workbench\">\n"
            + "  <section name=\"twp\">\n"
            + "    <item key=\"server\" value=\"10.0.0.5\"/>\n"
            + "    <item key=\"port\" value=\"not-a-port\"/>\n"
            + "    <item key=\"loginID\" value=\"user1\"/>\n"
            + "    <item key=\"repositoryID\" value=\"R1\"/>\n"
            + "    <item key=\"remoteMountPoint\" value=\"/remote\"/>\n"
            + "  </section>\n"
            + "</section>\n";
    Path ws1 = writeWorkspaceXml("ws-bad-port", nonNumericXml);
    assertThrows(IllegalArgumentException.class, () -> DialogSettingsReader.load(ws1, "twp"));

    String zeroPortXml = nonNumericXml.replace("not-a-port", "0");
    Path ws2 = writeWorkspaceXml("ws-zero-port", zeroPortXml);
    assertThrows(IllegalArgumentException.class, () -> DialogSettingsReader.load(ws2, "twp"));
  }

  @Test
  void missingSettingsFileThrowsIoException() {
    Path emptyWs = tempDir.resolve("empty-ws");
    assertThrows(IOException.class, () -> DialogSettingsReader.load(emptyWs, "twp"));
  }

  @Test
  void nullOrBlankArgumentsThrowIllegalArgumentException() throws Exception {
    Path ws = installFixtureWorkspace();
    assertThrows(IllegalArgumentException.class, () -> DialogSettingsReader.load(null, "twp"));
    assertThrows(IllegalArgumentException.class, () -> DialogSettingsReader.load(ws, null));
    assertThrows(IllegalArgumentException.class, () -> DialogSettingsReader.load(ws, "   "));
  }

  @Test
  void projectConfigImmutabilityAndEquality() {
    Mapping m1 = new Mapping("/src", "/vcs/src", true);
    Mapping m2 = new Mapping("/src", "/vcs/src", true);
    assertEquals(m1, m2);
    assertEquals(m1.hashCode(), m2.hashCode());
    assertTrue(m1.toString().contains("/vcs/src"));

    ProjectConfig c1 =
        new ProjectConfig(
            "twp", "host", 5230, "u", "R", "/vcs", null, Collections.singletonList(m1));
    ProjectConfig c2 =
        new ProjectConfig(
            "twp", "host", 5230, "u", "R", "/vcs", "", Collections.singletonList(m2));
    ProjectConfig c3 =
        new ProjectConfig("twpadm", "host", 5230, "u", "R", "/vcs", "", Collections.<Mapping>emptyList());

    assertEquals("", c1.getLocalMountPoint());
    assertEquals(c1, c2);
    assertEquals(c1.hashCode(), c2.hashCode());
    assertNotEquals(c1, c3);
    assertTrue(c1.toString().contains("twp"));
    assertThrows(UnsupportedOperationException.class, () -> c1.getMappings().clear());
  }
}
