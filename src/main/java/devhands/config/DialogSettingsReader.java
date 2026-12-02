package devhands.config;

import devhands.model.ProjectConfig;
import devhands.model.ProjectConfig.Mapping;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.EntityResolver;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

public final class DialogSettingsReader {

  public static final Path RELATIVE_SETTINGS_PATH =
      Paths.get(".metadata", ".plugins", "com.deveye.plugin", "dialog_settings.xml");

  private static final String[] REQUIRED_KEYS = {
    "server", "port", "loginID", "repositoryID", "remoteMountPoint"
  };

  private DialogSettingsReader() {}

  public static ProjectConfig load(Path workspace, String projectName) throws IOException {
    if (workspace == null) {
      throw new IllegalArgumentException("workspace must not be null");
    }
    String normalizedProject = normalizeProjectName(projectName);
    Path settingsXml = workspace.resolve(RELATIVE_SETTINGS_PATH);
    return loadFromFile(settingsXml, normalizedProject);
  }

  public static ProjectConfig loadFromFile(Path settingsXml, String projectName)
      throws IOException {
    if (settingsXml == null) {
      throw new IllegalArgumentException("settingsXml must not be null");
    }
    String normalizedProject = normalizeProjectName(projectName);

    Document document = parseXml(settingsXml);
    Element root = document.getDocumentElement();
    if (root == null) {
      throw new IllegalArgumentException("Empty XML root in " + settingsXml);
    }

    Element projectSection = findChildSection(root, normalizedProject);
    if (projectSection == null) {
      throw new IllegalArgumentException(
          "Project '" + normalizedProject + "' not found in " + settingsXml);
    }

    Map<String, String> items = readDirectItems(projectSection);
    validateRequiredKeys(items, normalizedProject, settingsXml);

    String server = items.get("server").trim();
    int port = parsePort(items.get("port").trim(), normalizedProject);
    String loginId = items.get("loginID").trim();
    String repositoryId = items.get("repositoryID").trim();
    String remoteMountPoint = items.get("remoteMountPoint").trim();
    String rawLocalMount = items.get("localMountPoint");
    String localMountPoint = rawLocalMount == null ? "" : rawLocalMount.trim();

    List<Mapping> mappings = readMappings(projectSection, normalizedProject);

    return new ProjectConfig(
        normalizedProject,
        server,
        port,
        loginId,
        repositoryId,
        remoteMountPoint,
        localMountPoint,
        mappings);
  }

  private static String normalizeProjectName(String projectName) {
    if (projectName == null || projectName.trim().isEmpty()) {
      throw new IllegalArgumentException("projectName must not be null or blank");
    }
    return projectName.trim();
  }

  private static Document parseXml(Path settingsXml) throws IOException {
    DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
    configureSecureXml(dbf);
    try (InputStream in = Files.newInputStream(settingsXml)) {
      DocumentBuilder builder = dbf.newDocumentBuilder();
      builder.setEntityResolver(
          new EntityResolver() {
            @Override
            public InputSource resolveEntity(String publicId, String systemId) {
              return new InputSource(new StringReader(""));
            }
          });
      return builder.parse(in);
    } catch (ParserConfigurationException e) {
      throw new IllegalStateException("XML parser configuration failed", e);
    } catch (SAXException e) {
      throw new IllegalArgumentException("Malformed XML in " + settingsXml, e);
    }
  }

  private static void configureSecureXml(DocumentBuilderFactory dbf) {
    dbf.setNamespaceAware(false);
    dbf.setXIncludeAware(false);
    dbf.setExpandEntityReferences(false);
    trySetFeature(dbf, XMLConstants.FEATURE_SECURE_PROCESSING, true);
    trySetFeature(dbf, "http://xml.org/sax/features/external-general-entities", false);
    trySetFeature(dbf, "http://xml.org/sax/features/external-parameter-entities", false);
    trySetFeature(dbf, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
  }

  private static void trySetFeature(DocumentBuilderFactory dbf, String feature, boolean value) {
    try {
      dbf.setFeature(feature, value);
    } catch (ParserConfigurationException ignored) {
      // Feature not supported by underlying JAXP provider; safe fallback via EntityResolver.
    }
  }

  private static Element findChildSection(Element parent, String sectionName) {
    for (Element child : childElementsByTag(parent, "section")) {
      if (sectionName.equals(child.getAttribute("name"))) {
        return child;
      }
    }
    return null;
  }

  private static Map<String, String> readDirectItems(Element section) {
    Map<String, String> items = new LinkedHashMap<String, String>();
    for (Element item : childElementsByTag(section, "item")) {
      if (item.hasAttribute("key")) {
        String key = item.getAttribute("key");
        String value = item.hasAttribute("value") ? item.getAttribute("value") : "";
        items.put(key, value);
      }
    }
    return items;
  }

  private static void validateRequiredKeys(
      Map<String, String> items, String projectName, Path settingsXml) {
    List<String> missing = new ArrayList<String>();
    for (String key : REQUIRED_KEYS) {
      String value = items.get(key);
      if (value == null || value.trim().isEmpty()) {
        missing.add(key);
      }
    }
    if (!missing.isEmpty()) {
      throw new IllegalArgumentException(
          "Missing required DialogSettings keys for project '"
              + projectName
              + "' in "
              + settingsXml
              + ": "
              + missing);
    }
  }

  private static int parsePort(String rawPort, String projectName) {
    final int port;
    try {
      port = Integer.parseInt(rawPort);
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException(
          "Invalid port '" + rawPort + "' for project '" + projectName + "'", e);
    }
    if (port <= 0 || port > 65535) {
      throw new IllegalArgumentException(
          "Port out of range (1..65535) for project '" + projectName + "': " + port);
    }
    return port;
  }

  private static List<Mapping> readMappings(Element projectSection, String projectName) {
    List<Mapping> mappings = new ArrayList<Mapping>();
    for (Element childSec : childElementsByTag(projectSection, "section")) {
      String name = childSec.getAttribute("name");
      if ("Mappings".equalsIgnoreCase(name) || "map".equalsIgnoreCase(name)) {
        List<Element> subSections = childElementsByTag(childSec, "section");
        if (!subSections.isEmpty()) {
          for (Element subSec : subSections) {
            Mapping mapping = parseMappingSection(subSec, projectName);
            if (mapping != null) {
              mappings.add(mapping);
            }
          }
        } else {
          Mapping direct = parseMappingSection(childSec, projectName);
          if (direct != null) {
            mappings.add(direct);
          }
        }
      }
    }
    return mappings;
  }

  private static Mapping parseMappingSection(Element mappingSection, String projectName) {
    Map<String, String> items = readDirectItems(mappingSection);
    String local = items.get("local");
    String remote = items.get("remote");
    if ((local == null || local.trim().isEmpty()) && (remote == null || remote.trim().isEmpty())) {
      return null;
    }
    if (local == null || local.trim().isEmpty() || remote == null || remote.trim().isEmpty()) {
      throw new IllegalArgumentException(
          "Incomplete mapping section (requires both local and remote) in project '"
              + projectName
              + "'");
    }
    String recursiveStr = items.get("recursive");
    boolean recursive =
        recursiveStr == null || recursiveStr.trim().isEmpty()
            ? true
            : Boolean.parseBoolean(recursiveStr.trim());
    return new Mapping(local.trim(), remote.trim(), recursive);
  }

  private static List<Element> childElementsByTag(Element parent, String tagName) {
    List<Element> result = new ArrayList<Element>();
    NodeList children = parent.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node node = children.item(i);
      if (node.getNodeType() == Node.ELEMENT_NODE) {
        Element el = (Element) node;
        if (tagName.equals(el.getTagName())) {
          result.add(el);
        }
      }
    }
    return result;
  }
}
