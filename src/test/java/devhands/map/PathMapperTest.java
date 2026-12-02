package devhands.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import devhands.model.FileEntry;
import devhands.model.MappedFile;
import devhands.model.ProjectConfig;
import devhands.model.ProjectConfig.Mapping;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PathMapperTest {

  @Test
  void localFileUnderSrcRootAndFallbackRemoteMount() {
    FileEntry entry = new FileEntry("twp", "twp/main/java/A.java", "c");
    ProjectConfig cfg =
        new ProjectConfig(
            "twp", "h", 1, "u", "R", "/vcs/root", "", Collections.<Mapping>emptyList());

    MappedFile m = PathMapper.map(entry, cfg, Paths.get("/data/root"));

    assertEquals(entry, m.getEntry());
    assertEquals("twp", m.getEclipseProject());
    assertEquals(Paths.get("/data/root/src/twp/main/java/A.java"), m.getWorkspaceLocalFile());
    assertEquals("/vcs/root/twp/main/java/A.java", m.getVcsPath());
  }

  @Test
  void appliesMappingPrefixReplace() {
    FileEntry entry = new FileEntry("twp", "twp/main/java/A.java", "c");
    ProjectConfig cfg =
        new ProjectConfig(
            "twp",
            "h",
            1,
            "u",
            "R",
            "/vcs/root",
            "",
            Collections.singletonList(new Mapping("twp", "/mounted/twp", true)));

    MappedFile m = PathMapper.map(entry, cfg, Paths.get("/data/root"));

    assertEquals("/mounted/twp/main/java/A.java", m.getVcsPath());
    assertEquals(Paths.get("/data/root/src/twp/main/java/A.java"), m.getWorkspaceLocalFile());
  }

  @Test
  void appliesMappingWithLeadingAndTrailingSlashesAndExactMatch() {
    FileEntry nested = new FileEntry("twp", "twp/main/java/geps/A.java", "c");
    FileEntry exact = new FileEntry("twp", "twp/main/resources/app.xml", "c");
    ProjectConfig cfg =
        new ProjectConfig(
            "twp",
            "h",
            1,
            "u",
            "R",
            "/vcs/root",
            "/src",
            Arrays.asList(
                new Mapping("/twp/main/java/", "/repo/trunk/java/", true),
                new Mapping("/twp/main/resources/app.xml", "/repo/conf/app.xml", false)));

    MappedFile mappedNested = PathMapper.map(nested, cfg, Paths.get("/data/root"));
    MappedFile mappedExact = PathMapper.map(exact, cfg, Paths.get("/data/root"));

    assertEquals("/repo/trunk/java/geps/A.java", mappedNested.getVcsPath());
    assertEquals("/repo/conf/app.xml", mappedExact.getVcsPath());
  }

  @Test
  void longestMatchingMappingPrefixWinsAndRootMappingSupported() {
    FileEntry resEntry = new FileEntry("twp", "twp/main/resources/sql/q.xml", "c");
    FileEntry otherEntry = new FileEntry("twp", "twp/webapp/index.jsp", "c");
    ProjectConfig cfg =
        new ProjectConfig(
            "twp",
            "h",
            1,
            "u",
            "R",
            "/vcs/unused",
            "",
            Arrays.asList(
                new Mapping("/", "/vcs/root-mapped", true),
                new Mapping("twp", "/vcs/twp", true),
                new Mapping("twp/main/resources", "/vcs/twp-res", true)));

    assertEquals(
        "/vcs/twp-res/sql/q.xml",
        PathMapper.map(resEntry, cfg, Paths.get("/data/root")).getVcsPath());
    assertEquals(
        "/vcs/twp/webapp/index.jsp",
        PathMapper.map(otherEntry, cfg, Paths.get("/data/root")).getVcsPath());

    ProjectConfig rootOnlyCfg =
        new ProjectConfig(
            "twp",
            "h",
            1,
            "u",
            "R",
            "/vcs/unused",
            "",
            Collections.singletonList(new Mapping("/", "/vcs/root-mapped", true)));
    assertEquals(
        "/vcs/root-mapped/twp/webapp/index.jsp",
        PathMapper.map(otherEntry, rootOnlyCfg, Paths.get("/data/root")).getVcsPath());
  }

  @Test
  void mappingPrefixRespectsPathSegmentBoundary() {
    FileEntry entry = new FileEntry("twpadm", "twpadm/main/java/B.java", "c");
    ProjectConfig cfg =
        new ProjectConfig(
            "twpadm",
            "h",
            1,
            "u",
            "R",
            "/vcs/adm",
            "",
            Collections.singletonList(new Mapping("twp", "/mounted/twp", true)));

    MappedFile m = PathMapper.map(entry, cfg, Paths.get("/data/root"));

    assertEquals("/vcs/adm/twpadm/main/java/B.java", m.getVcsPath());
  }

  @Test
  void joinNormalizesSlashesAndHandlesRootMountPoint() {
    FileEntry entry = new FileEntry("twp", "twp/main/java/A.java", "c");
    ProjectConfig rootMountCfg =
        new ProjectConfig("twp", "h", 1, "u", "R", "/", "", Collections.<Mapping>emptyList());
    ProjectConfig trailingSlashCfg =
        new ProjectConfig(
            "twp", "h", 1, "u", "R", "/vcs/root///", "", Collections.<Mapping>emptyList());

    assertEquals(
        "/twp/main/java/A.java",
        PathMapper.map(entry, rootMountCfg, Paths.get("/data/root")).getVcsPath());
    assertEquals(
        "/vcs/root/twp/main/java/A.java",
        PathMapper.map(entry, trailingSlashCfg, Paths.get("/data/root")).getVcsPath());

    assertEquals("/a/b/c.java", PathMapper.join("a\\b\\", "\\c.java"));
    assertEquals("/", PathMapper.join("/", ""));
  }

  @Test
  void resolveEclipseProjectOverridesWhenMappedElseReturnsKey() {
    Map<String, String> projectMap = new HashMap<String, String>();
    projectMap.put("twp", "GEPS_TWP");

    assertEquals("GEPS_TWP", PathMapper.resolveEclipseProject("twp", projectMap));
    assertEquals("twpadm", PathMapper.resolveEclipseProject("twpadm", projectMap));
    assertEquals(
        "twp", PathMapper.resolveEclipseProject("twp", Collections.<String, String>emptyMap()));
    assertEquals("twp", PathMapper.resolveEclipseProject("twp", null));

    ProjectConfig resolvedCfg =
        new ProjectConfig(
            PathMapper.resolveEclipseProject("twp", projectMap),
            "h",
            1,
            "u",
            "R",
            "/vcs/root",
            "",
            Collections.<Mapping>emptyList());
    MappedFile mapped =
        PathMapper.map(
            new FileEntry("twp", "twp/main/java/A.java", "c"), resolvedCfg, Paths.get("/data/root"));
    assertEquals("GEPS_TWP", mapped.getEclipseProject());
  }

  @Test
  void rejectsInvalidArgumentsAndPathTraversal() {
    FileEntry validEntry = new FileEntry("twp", "twp/main/java/A.java", "c");
    ProjectConfig validCfg =
        new ProjectConfig(
            "twp", "h", 1, "u", "R", "/vcs/root", "", Collections.<Mapping>emptyList());
    Path srcRoot = Paths.get("/data/root");

    assertThrows(IllegalArgumentException.class, () -> PathMapper.map(null, validCfg, srcRoot));
    assertThrows(IllegalArgumentException.class, () -> PathMapper.map(validEntry, null, srcRoot));
    assertThrows(IllegalArgumentException.class, () -> PathMapper.map(validEntry, validCfg, null));

    assertThrows(
        IllegalArgumentException.class,
        () ->
            PathMapper.map(
                new FileEntry("twp", "twp/../../etc/passwd", "c"), validCfg, srcRoot));
    assertThrows(
        IllegalArgumentException.class,
        () -> PathMapper.map(new FileEntry("twp", "/abs/path/A.java", "c"), validCfg, srcRoot));
    assertThrows(
        IllegalArgumentException.class,
        () -> PathMapper.map(new FileEntry("twp", "   ", "c"), validCfg, srcRoot));

    assertThrows(IllegalArgumentException.class, () -> PathMapper.resolveEclipseProject(null, null));
    assertThrows(
        IllegalArgumentException.class, () -> PathMapper.resolveEclipseProject("  ", null));
    assertThrows(
        IllegalArgumentException.class,
        () -> PathMapper.resolveEclipseProject("twp", Collections.singletonMap("twp", "   ")));
  }

  @Test
  void mappedFileEqualityAndNullChecks() {
    FileEntry e1 = new FileEntry("twp", "twp/A.java", "c");
    Path local = Paths.get("/data/root/src/twp/A.java");
    MappedFile m1 = new MappedFile(e1, "twp", "/vcs/twp/A.java", local);
    MappedFile m2 = new MappedFile(e1, "twp", "/vcs/twp/A.java", local);
    MappedFile m3 = new MappedFile(e1, "GEPS_TWP", "/vcs/twp/A.java", local);

    assertEquals(m1, m2);
    assertEquals(m1.hashCode(), m2.hashCode());
    assertNotEquals(m1, m3);
    assertTrue(m1.toString().contains("/vcs/twp/A.java"));

    assertThrows(NullPointerException.class, () -> new MappedFile(null, "twp", "/v", local));
    assertThrows(NullPointerException.class, () -> new MappedFile(e1, null, "/v", local));
    assertThrows(NullPointerException.class, () -> new MappedFile(e1, "twp", null, local));
    assertThrows(NullPointerException.class, () -> new MappedFile(e1, "twp", "/v", null));
  }

  @Test
  void mapIntoUsesProjectDirForLocalFileButKeepsVcsPath() {
    FileEntry entry = new FileEntry("twpadm", "twpadm/main/java/A.java", "c");
    ProjectConfig cfg =
        new ProjectConfig(
            "twpadm", "h", 1, "u", "R", "/vcs/root", "", Collections.<Mapping>emptyList());
    MappedFile m = PathMapper.mapInto(entry, cfg, Paths.get("/ws/twpadm"));
    assertEquals(Paths.get("/ws/twpadm/main/java/A.java"), m.getWorkspaceLocalFile());
    assertEquals("/vcs/root/twpadm/main/java/A.java", m.getVcsPath());
    assertThrows(
        IllegalArgumentException.class,
        () -> PathMapper.mapInto(new FileEntry("twpadm", "twpadm/../x/A.java", "c"), cfg, Paths.get("/ws/twpadm")));
  }

  @Test
  void mapIntoWithVcsSubdirDropsProjectKeyFromVcsPath() {
    FileEntry entry = new FileEntry("twpadm", "twpadm/main/java/A.java", "c");
    ProjectConfig cfg =
        new ProjectConfig(
            "twp_admin", "h", 1, "u", "R", "/geps-twpadm", "", Collections.<Mapping>emptyList());
    MappedFile m = PathMapper.mapInto(entry, cfg, Paths.get("/ws/twp_admin/src"), "src");
    assertEquals(Paths.get("/ws/twp_admin/src/main/java/A.java"), m.getWorkspaceLocalFile());
    assertEquals("/geps-twpadm/src/main/java/A.java", m.getVcsPath());
    assertEquals(
        "/geps-twpadm/main/java/A.java",
        PathMapper.mapInto(entry, cfg, Paths.get("/ws/twp_admin/src"), "").getVcsPath());
  }

  @Test
  void eclipseProjectCliMapWinsOverEnvMap() {
    java.util.Map<String, String> env = new java.util.HashMap<String, String>();
    env.put("twpadm", "twp_admin");
    java.util.Map<String, String> cli = new java.util.HashMap<String, String>();
    assertEquals("twp_admin", PathMapper.resolveEclipseProject("twpadm", cli, env));
    assertEquals("twp", PathMapper.resolveEclipseProject("twp", cli, env));
    cli.put("twpadm", "X");
    assertEquals("X", PathMapper.resolveEclipseProject("twpadm", cli, env));
  }
}
