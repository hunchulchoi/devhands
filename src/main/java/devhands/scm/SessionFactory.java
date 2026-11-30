package devhands.scm;

import devhands.model.ProjectConfig;

public interface SessionFactory {

  DevEyeOps open(ProjectConfig config, String password) throws Exception;
}
