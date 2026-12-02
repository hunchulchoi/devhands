package devhands.env;

import devhands.config.AppProperties;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Maps {@link AppProperties} (devhands.properties) to the {@link EnvConfig} that ApplyService uses. */
public final class EnvAdapter {

  private EnvAdapter() {}

  /** @param deveyePassword already-decrypted DevEye password (may be empty) */
  public static EnvConfig fromProps(AppProperties p, String deveyePassword) {
    Map<String, java.nio.file.Path> roots = new HashMap<String, java.nio.file.Path>();
    for (Map.Entry<String, java.nio.file.Path> e : p.getSrcRootOverrides().entrySet()) {
      roots.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
    }
    return new EnvConfig(p.getSrcRoot(), p.getEclipseWorkspace(), deveyePassword, "", roots)
        .withMappings(p.getProjectNames(), p.getVcsSubdirAll(), p.getVcsSubdirs());
  }
}
