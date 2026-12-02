package devhands.scm;

import devhands.env.EnvConfig;
import devhands.model.ApplyMode;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;

public final class ApplyRequest {
  private Path patchDir;
  private EnvConfig env;
  private Path filesPath;
  private ApplyMode mode = ApplyMode.ALL;
  private boolean dryRun;
  private boolean skipCopy;
  private String password;
  private Map<String, String> sridMap = Collections.emptyMap();
  private boolean autoConfirm;
  private boolean dbHandled;
  private Map<String, String> projectMap = Collections.emptyMap();
  private SessionFactory sessionFactory;
  private ProjectConfigLoader configLoader;
  private ConfirmPrompt confirmPrompt;

  public Path getPatchDir() {
    return patchDir;
  }

  public ApplyRequest setPatchDir(Path patchDir) {
    this.patchDir = patchDir;
    return this;
  }

  public EnvConfig getEnv() {
    return env;
  }

  public ApplyRequest setEnv(EnvConfig env) {
    this.env = env;
    return this;
  }

  public Path getFilesPath() {
    return filesPath;
  }

  public ApplyRequest setFilesPath(Path filesPath) {
    this.filesPath = filesPath;
    return this;
  }

  public ApplyMode getMode() {
    return mode;
  }

  public ApplyRequest setMode(ApplyMode mode) {
    this.mode = mode == null ? ApplyMode.ALL : mode;
    return this;
  }

  public boolean isDryRun() {
    return dryRun;
  }

  public ApplyRequest setDryRun(boolean dryRun) {
    this.dryRun = dryRun;
    return this;
  }

  public boolean isSkipCopy() {
    return skipCopy;
  }

  public ApplyRequest setSkipCopy(boolean skipCopy) {
    this.skipCopy = skipCopy;
    return this;
  }

  public String getPassword() {
    return password;
  }

  public ApplyRequest setPassword(String password) {
    this.password = password;
    return this;
  }

  public Map<String, String> getSridMap() {
    return sridMap;
  }

  public ApplyRequest setSridMap(Map<String, String> sridMap) {
    this.sridMap = sridMap == null ? Collections.<String, String>emptyMap() : sridMap;
    return this;
  }

  public boolean isAutoConfirm() {
    return autoConfirm;
  }

  public ApplyRequest setAutoConfirm(boolean autoConfirm) {
    this.autoConfirm = autoConfirm;
    return this;
  }

  /** True when caller already ran/decided 2_db SQL (GUI): skip the "2_db present" confirm. */
  public boolean isDbHandled() {
    return dbHandled;
  }

  public ApplyRequest setDbHandled(boolean dbHandled) {
    this.dbHandled = dbHandled;
    return this;
  }

  public Map<String, String> getProjectMap() {
    return projectMap;
  }

  public ApplyRequest setProjectMap(Map<String, String> projectMap) {
    this.projectMap = projectMap == null ? Collections.<String, String>emptyMap() : projectMap;
    return this;
  }

  public SessionFactory getSessionFactory() {
    return sessionFactory;
  }

  public ApplyRequest setSessionFactory(SessionFactory sessionFactory) {
    this.sessionFactory = sessionFactory;
    return this;
  }

  public ProjectConfigLoader getConfigLoader() {
    return configLoader;
  }

  public ApplyRequest setConfigLoader(ProjectConfigLoader configLoader) {
    this.configLoader = configLoader;
    return this;
  }

  public ConfirmPrompt getConfirmPrompt() {
    return confirmPrompt;
  }

  public ApplyRequest setConfirmPrompt(ConfirmPrompt confirmPrompt) {
    this.confirmPrompt = confirmPrompt;
    return this;
  }
}
