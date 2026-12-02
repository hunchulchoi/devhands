package devhands.scm;

import devhands.model.ProjectConfig;
import java.nio.file.Path;

public interface ProjectConfigLoader {

  ProjectConfig load(Path workspace, String eclipseProject) throws Exception;
}
