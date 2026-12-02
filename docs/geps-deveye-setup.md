# GEPS 개발 PC DevEye 구조와 devhands 설정

2026-12-02 개발 PC 화면으로 확인한 구조.

## DevEye 저장소

- Repository: `GEPS64(차세대)`
- 원격 경로와 Eclipse 프로젝트

| 원격 경로 (Remote path) | Eclipse 프로젝트 | System (SR) | FILES 키 |
|---|---|---|---|
| `/geps-twp` | `twp` | 종합복지포털(TWP) | `twp` |
| `/geps-twpadm` | `twp_admin` | 종합복지포털관리자(TWPADM) | `twpadm` |

- 원격 폴더 아래: `.settings`, `src`, `target`. `src` 아래 `main`, `test`.
- Eclipse 프로젝트 폴더도 같은 모양 (`<workspace>/twp/src/main/...`).
- 패치(SVN 경로 기준) `1_src/src/twp/main/...` = DevEye `/geps-twp/src/main/...`.

## 경로 대응

| 패치 FILES 줄 | 로컬 파일 | DevEye |
|---|---|---|
| `twp/main/java/A.java` | `<ws>/twp/src/main/java/A.java` | `/geps-twp/src/main/java/A.java` |
| `twpadm/main/java/B.java` | `<ws>/twp_admin/src/main/java/B.java` | `/geps-twpadm/src/main/java/B.java` |

## `.env`

```
ECLIPSE_WORKSPACE=C:/.../workspace
DEVEYE_PASSWORD=...
PROJECT_TWP=twp
PROJECT_TWPADM=twp_admin
SRC_ROOT_TWP=C:/.../workspace/twp/src
SRC_ROOT_TWPADM=C:/.../workspace/twp_admin/src
VCS_SUBDIR=src
```

- `PROJECT_TWPADM`: FILES 키 `twpadm` 과 Eclipse 프로젝트 이름 `twp_admin` 이 달라서 필요.
- `VCS_SUBDIR=src`: VCS 경로 = `{remoteMountPoint}/src/{FILES 경로에서 twp/·twpadm/ 뺀 나머지}`.
- `remoteMountPoint` 는 DevEye 설정(`dialog_settings.xml`)에서 읽는다. 화면 값은 `/geps-twp` (앞에 `$` 없음).

## 실행 (Windows)

```bat
cd devhands
scripts\devhands.cmd apply --patch C:\...\twp-patch-20261202-38 --dry-run
scripts\devhands.cmd apply --patch C:\...\twp-patch-20261202-38
```

- 처음엔 `--dry-run`. 줄마다 `-> VCS 경로` 가 위 표와 같은지, 이미 있는 파일이 `LOCK` 으로 나오는지 본다 (`ADDFILE` 이면 경로가 틀림).
- FILES 에 `# srid` 가 없으면 프로젝트마다 개발 단계 SR 을 조회한다. 1개면 확인(`-y` 자동), 2개 이상이면 `--srid-map twp=…,twpadm=…`.
- `2_db/` 가 있으면 DB 먼저 반영하라는 경고가 나온다 (중단하지 않음).

## 테스트 (`devhands test`)

Eclipse 프로젝트에 테스트 파일을 넣지 않고, 작업 폴더에서 돌린다.

- 작업 폴더 `{TEST_WORK_DIR}/twp` = `{SRC_ROOT_TWP}/main` (패치 덮어쓴 뒤) + 테스트 키트 `twp/{pom.xml, test/, local/}`. twpadm 도 같음.
- `mvn -o -B -Plocal clean test` 를 오프라인 Maven(`MAVEN_HOME`) + 라이브러리(`MAVEN_REPO`)로 돌림. 전체 출력은 `{TEST_WORK_DIR}/<앱>-mvn.log`.
- 기본은 단위 테스트(`*Test`). `--it` 이면 DB 통합 테스트(`*IT`)도: `.env` 의 `ORACLE_JDBC_URL`·`ORACLE_OWNER_USER`·`ORACLE_OWNER_PASSWORD` 로 `local/resources/db.properties` 를 채움. 테스트 데이터는 테스트 안에서 만들고 롤백한다.
- 오프라인 Maven·라이브러리 묶음: `twp-mvn-offline-YYYYMMDD.egg` (Maven 3.9.9 + m2-repository, 약 83MB).

```bat
scripts\devhands.cmd test --patch C:\...\twp-patch-...      (키트 = {patch}\5_testkit)
scripts\devhands.cmd test --kit C:\...\twp-testkit --it
scripts\devhands.cmd test --project twpadm --test "AdmSkiSess*"
```

- 결과: 앱마다 `OK|FAIL Tests run: n, Failures: n ... / BUILD ...`, 실패한 테스트 줄. 하나라도 실패하면 종료 코드 1.
- 키트는 소스와 같은 버전이어야 한다 (패치를 덮어쓴 뒤 그 패치의 키트로).
- 통합 테스트 중 일부는 데이터에 기대는 것이 있다 (예: `MsgTmpltMapperIT` 는 알림톡 템플릿 코드 값을 비교). 내부 DB 데이터가 다르면 그 테스트는 실패할 수 있다.

## 아직 안 해 본 것

- 개발 PC 에서 실제 dry-run, `devhands test` (2026-12-02 기준). 맥에서는 같은 구조(가짜 Eclipse src + 키트 + 오프라인 Maven)로 단위 293·476건 통과, `--it` 은 개발 DB 데이터 차이로 `MsgTmpltMapperIT` 만 실패.
