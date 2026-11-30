package devhands.scm;

public final class SrSummary {
  private final String srid;
  private final String title;
  private final String systemId;
  private final String systemNm;

  public SrSummary(String srid, String title, String systemId, String systemNm) {
    this.srid = srid == null ? "" : srid;
    this.title = title == null ? "" : title;
    this.systemId = systemId == null ? "" : systemId;
    this.systemNm = systemNm == null ? "" : systemNm;
  }

  public String getSrid() {
    return srid;
  }

  public String getTitle() {
    return title;
  }

  public String getSystemId() {
    return systemId;
  }

  public String getSystemNm() {
    return systemNm;
  }

  @Override
  public String toString() {
    return srid + " " + title + (systemNm.isEmpty() ? "" : " (" + systemNm + ")");
  }
}
