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

## 아직 안 해 본 것

- 개발 PC 에서 실제 dry-run (2026-12-02 기준).
