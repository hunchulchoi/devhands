# devhands

패치 디렉터리를 받아 DevEye에 일괄 checkout(LOCK) → 소스 덮어쓰기 → checkin(COMMIT/ADDFILE) 하는 CLI.

## 사전 준비

- Java 8, Maven
- `libs/com.deveye.plugin_*.jar` (DevEye 플러그인 JAR)
- DevEye 라이브러리 추출 (최초 1회, `scripts/devhands`가 `libs/extracted/*.jar` 없으면 자동 실행):

```bash
./scripts/extract-deveye-libs.sh
```

- Eclipse workspace에 DevEye 프로젝트 설정(`dialog_settings.xml`)이 있어야 함:
  `{ECLIPSE_WORKSPACE}/.metadata/.plugins/com.deveye.plugin/dialog_settings.xml`

`./scripts/devhands`는 필요 시 `mvn -q -DskipTests package`로 jar를 빌드한 뒤 `devhands.Main`을 실행한다.

## Windows

Git Bash 없이 `scripts\devhands.cmd`로 실행한다 (Java 8 필요, `java`가 PATH에 있어야 함).

```bat
cd devhands
copy .env.example .env
scripts\devhands.cmd apply --patch C:\path\to\twp-patch-20261202-38 --dry-run
```

- `libs\extracted\*.jar`가 없으면 `scripts\extract-deveye-libs.cmd`가 플러그인 JAR에서 꺼낸다 (Windows 10 이상 `tar`).
- `target\devhands-*.jar`가 있으면 Maven 없이 실행한다. 없을 때만 `mvn package`.
- picocli는 `target\lib\picocli-4.7.6.jar`를 먼저 찾는다. 인터넷 없는 PC로 옮길 때는 이 파일과 jar를 같이 가져간다.
- `.cmd` 파일은 CP949·CRLF로 저장한다 (cmd.exe가 한글 주석을 읽음).

## 패치 레이아웃

```
twp-patch-20261130-35/
├── 1_src/src/twp/...          # {SRC_ROOT}/src/ 아래로 덮어쓸 소스
├── 1_src/src/twpadm/...
├── 2_db/                      # 선택. 있으면 경고만 출력
└── *-FILES.txt                # checkin 대상 목록 (패치당 1개)
```

- `--files` 미지정 시 `{patch}/*-FILES.txt`가 정확히 1개여야 함 (0개/2개 이상이면 에러 → `--files` 사용).
- 덮어쓰기는 `1_src/src` 전체를 `{SRC_ROOT}/src`로 복사한다 (FILES에 없는 파일도 복사됨). checkin 대상은 FILES 줄만.

## `.env`

기본 경로는 현재 디렉터리의 `.env` (`--env`로 변경). 예시는 `.env.example`.

```
ECLIPSE_WORKSPACE=/path/to/eclipse-ws
SRC_ROOT=/path/to/source-root
DEVEYE_PASSWORD=secret
```

| 키 | 필수 | 설명 |
|---|---|---|
| `SRC_ROOT` | △ | 한 폴더 아래 `src/twp`, `src/twpadm`이 있을 때. 하위 `src/`에 패치 덮어씀 |
| `SRC_ROOT_<PROJECT>` | △ | 프로젝트별 폴더 (`main/`이 바로 아래). 예: `SRC_ROOT_TWP`, `SRC_ROOT_TWPADM`. `SRC_ROOT`보다 우선 |
| `ECLIPSE_WORKSPACE` | O | DialogSettings 위치 (`--workspace`가 우선) |
| `DEVEYE_PASSWORD` | O | `--password`가 우선. 비어 있으면 에러 (dry-run 포함) |

| `PROJECT_<PROJECT>` | | FILES 프로젝트 키 → Eclipse 프로젝트명. 예: `PROJECT_TWPADM=twp_admin`. `--project-map`이 우선 |
| `VCS_SUBDIR` / `VCS_SUBDIR_<PROJECT>` | | 지정하면 VCS 경로 = `remoteMountPoint/<VCS_SUBDIR>/<path에서 프로젝트 키 뺀 나머지>` (mapping 무시). 없으면 예전 규칙 |

### GEPS 개발 PC (Eclipse 프로젝트 `twp`=`$/geps-twp`, `twp_admin`=`$/geps-twpadm`, 각각 안에 `src/`)

```
PROJECT_TWP=twp
PROJECT_TWPADM=twp_admin
SRC_ROOT_TWP=C:/.../workspace/twp/src
SRC_ROOT_TWPADM=C:/.../workspace/twp_admin/src
VCS_SUBDIR=src
```

`twpadm/main/java/A.java` → 로컬 `.../twp_admin/src/main/java/A.java`, VCS `{twp_admin의 remoteMountPoint}/src/main/java/A.java`.
**처음에는 `--dry-run`으로 각 줄의 `-> VCS 경로`가 DevEye에서 보이는 경로와 같은지, 있는 파일이 `ADDFILE`이 아니라 `LOCK`으로 나오는지 확인한다.**

`SRC_ROOT`와 `SRC_ROOT_<PROJECT>` 중 하나는 있어야 한다. twp·twpadm을 따로 체크아웃했으면 둘 다 적는다:

```
SRC_ROOT_TWP=C:/eGovFrame/workspace/twp
SRC_ROOT_TWPADM=C:/eGovFrame/workspace/twpadm
```

패치의 `1_src/src/twp/main/...` → `{SRC_ROOT_TWP}/main/...`, `1_src/src/twpadm/...` → `{SRC_ROOT_TWPADM}/...`. checkin 업로드 파일도 같은 위치다.

**SRID는 `.env`에 두지 않는다.** FILES 헤더 또는 `--srid-map`을 사용.

## FILES.txt

UTF-8. `#` 줄은 주석/헤더. 본문은 `path<TAB>comment`. comment 비어 있으면 에러.

```
# patch: twp-patch-20261130-35
# srid.twp: 282
# srid.twpadm: 283
twp/main/java/geps/user/bbs/web/UserBbsCtrl.java	[282] System.out 삭제
twpadm/main/resources/egovframework/sqlmap/sql-mapper-config.xml	[283] defaultFetchSize 100
```

- `# srid.twp:` / `# srid.twpadm:` — 프로젝트별 Work SR. (`# srid.<project>:`)
- path 첫 세그먼트가 프로젝트 키 (`twp`, `twpadm`). `--project-map twp=Name1`로 Eclipse 프로젝트명 오버라이드.
- 로컬 파일: `{SRC_ROOT_<PROJECT>}/{path에서 프로젝트 키를 뺀 나머지}`, 없으면 `{SRC_ROOT}/src/{path}`.
- comment의 `[282]`는 SRID로 쓰이지 않음 (checkin comment일 뿐).

## SRID 결정

프로젝트마다 로그인 후 `MySRList`(개발 단계 SR만 후보)를 조회한다.

1. SRID 지정됨 (`--srid-map` > FILES `# srid.<project>:` > FILES `# srid:`)
   - 후보 목록에 없거나 개발 단계가 아니면 → 해당 프로젝트 중단 (`ERROR [project] ...`).
2. SRID 미지정
   - 후보 0개 → 중단. SR 등록 후 헤더 추가 안내.
   - 후보 1개 → `Use this SRID? [y/N]` 확인. `y`만 진행, 그 외 중단. `--yes`/`-y`면 자동 승인.
   - 후보 2개 이상 → 중단 + 후보 목록. `# srid.<project>: <SRID>` 헤더 또는 `--srid-map` 필요.

`--dry-run`에서도 같은 조회/확인을 수행한다 (SCM 변경만 없음).

## 실행 흐름 (`--mode all`)

1. `2_db/`에 파일이 있으면 `[WARN]` + 목록 출력 후 `DB scripts already run? Continue? [y/N]`. `N`이면 중단. `--yes`면 확인 생략.
2. FILES 파싱, 프로젝트별 그룹화.
3. 프로젝트별: 로그인 → SRID 결정 → 파일별 VCS 존재 확인
   - 존재 → **checkout(LOCK)**
   - 미존재 → ADD 대상으로 표시 (checkin 시 **ADDFILE**)
4. 덮어쓰기: `1_src/src` → `{SRC_ROOT}/src` (LOCK 이후에만 수행; `--skip-copy`면 생략)
5. 파일별 **checkin(COMMIT)** 또는 **ADDFILE** (SRID + 파일별 comment)
6. logout + 리포트

모드:

| `--mode` | 동작 |
|---|---|
| `all` (기본) | 위 전체 흐름 |
| `checkout` | 3단계까지 (LOCK만). 덮어쓰기/checkin 없음. 미존재 파일은 `ADDFILE SKIPPED` |
| `checkin` | LOCK 생략. 덮어쓰기 후 COMMIT/ADDFILE |

## CLI

```bash
./scripts/devhands apply --patch /path/to/twp-patch-20261130-35
```

옵션:

| 옵션 | 설명 |
|---|---|
| `--patch <dir>` | 패치 루트. 없으면 `Patch directory: ` 질문 (`--yes`면 필수) |
| `--env <file>` | env 파일 (기본 `./.env`) |
| `--workspace <dir>` | `ECLIPSE_WORKSPACE` 오버라이드 |
| `--files <file>` | FILES.txt (기본 `{patch}/*-FILES.txt` 1개) |
| `--password <pw>` | `DEVEYE_PASSWORD` 오버라이드 |
| `--srid-map twp=282,twpadm=283` | 프로젝트별 SRID |
| `--project-map twp=Name1,twpadm=Name2` | 프로젝트 키 → Eclipse 프로젝트명 |
| `--mode all\|checkout\|checkin` | 기본 `all` |
| `--skip-copy` | 덮어쓰기 생략 (이미 반영된 트리) |
| `--dry-run` | LOCK/COMMIT/ADDFILE/실제 복사 없음. 로그인·SRID 조회·확인·경고는 수행 |
| `--yes`, `-y` | 2_db 확인·단일 SR 확인 자동 승인 (다중 SR은 거부) |
| `-h`, `--help` | 도움말 |

예시:

```bash
# 미리보기
./scripts/devhands apply --patch /path/to/patch --dry-run

# SRID를 CLI로 지정
./scripts/devhands apply --patch /path/to/patch --srid-map twp=282,twpadm=283

# 단일 SR 자동 승인 (CI)
./scripts/devhands apply --patch /path/to/patch --yes

# checkout 먼저, 나중에 checkin
./scripts/devhands apply --patch /path/to/patch --mode checkout
./scripts/devhands apply --patch /path/to/patch --mode checkin

# 이미 소스 반영됨
./scripts/devhands apply --patch /path/to/patch --skip-copy
```

출력: 파일별 행(`LOCK`/`COMMIT`/`ADDFILE`, 상태 OK/FAIL/DRY_RUN/SKIPPED), 확정된 `SRID <project>=<id>`, 마지막 줄 `Summary: LOCK ok=.. COMMIT ok=.. ADDFILE ok=.. dry-run=.. fail=..`. 경고/에러 메시지는 stderr.

## Exit code

| 코드 | 의미 |
|---|---|
| 0 | 성공 |
| 1 | 실패 행 있음, 프로젝트 중단(`ERROR ...` 메시지), I/O 오류 |
| 2 | 사용법 오류 (패치/env/FILES 없음, 비밀번호 없음, 잘못된 옵션/맵/모드) |

## twp·twpadm 테스트 (`devhands test`)

테스트 키트 + 패치 덮어쓴 소스로 오프라인 Maven 테스트. `docs/geps-deveye-setup.md` 의 "테스트" 참고.

```bash
./scripts/devhands test --patch /path/to/patch          # 단위 테스트
./scripts/devhands test --patch /path/to/patch --it     # + DB 통합 테스트
```

## 테스트

```bash
mvn test
```
