# DevEye 배치 Checkout / Checkin CLI 설계

날짜: 2026-11-30  
상태: 확정 (패치 디렉터리 + .env + 2_db 경고 반영)

## 1. 목표

패치 폴더 경로를 받아:

1. (있으면) `2_db` **DB 선행 작업 경고**
2. `.env`의 소스 루트에 `1_src/src` **덮어쓰기**
3. FILES 목록 기준 DevEye **checkout(LOCK) → checkin(COMMIT)**

- 입력: `--patch /path/to/twp-patch-YYYYMMDD-NN`
- 설정: `.env` (SRC_ROOT, workspace, password) + Eclipse DevEye `dialog_settings.xml`
- 프로토콜: `libs` DevEye 클라이언트 JAR (`VcsClient`)
- 모듈/프로젝트: `twp`, `twpadm` (각각 별도 DevEye 프로젝트)

## 2. 배경 (JAR 분석 요약)

| 개념 | 구현 |
|---|---|
| Checkout | `VcsClient.LOCK(repoId, vcsPath, "0")` — SR 미등록 |
| Checkin | `VcsClient.COMMIT(localFile, repoId, vcsPath, workSRID, false, comment)` |
| SR 목록 | `VcsClient.getSCMMySRList()` |
| 설정 저장 | `{workspace}/.metadata/.plugins/com.deveye.plugin/dialog_settings.xml` |
| 비밀번호 | DialogSettings 평문 없음 → `.env` / CLI |

## 3. 범위

### 포함 (v1)

- `--patch` 패치 디렉터리 입력
- `.env` 로드 (`SRC_ROOT`, `ECLIPSE_WORKSPACE`, `DEVEYE_PASSWORD`)
- FILES 헤더 프로젝트별 SRID (`# srid.twp:`, `# srid.twpadm:`)
- `2_db/` 존재 시 **경고만** 출력하고 계속 (선택 A)
- `1_src/src/` → `{SRC_ROOT}/src/` 덮어쓰기
- 패치 안 `*-FILES.txt` 자동 탐색 (또는 `--files`)
- FILES 파싱 (path + comment)
- 모듈별 DialogSettings 로드
- checkout / checkin / all
- 파일별 comment → COMMIT
- 성공/실패 리포트

### 제외 (v1)

- `2_db` SQL 자동 실행
- 삭제/Destroy
- 시큐어코딩 연동
- DialogSettings 비밀번호 복호화
- Eclipse UI

## 4. 패치 디렉터리 레이아웃

```
twp-patch-20261130-35/
├── 1_src/src/twp/...
├── 1_src/src/twpadm/...
├── 2_db/                 # 있으면 경고
├── *-FILES.txt
└── README.md
```

## 5. `.env`

프로젝트 루트 또는 `--env` 경로. 예:

```
ECLIPSE_WORKSPACE=/path/to/eclipse-ws
SRC_ROOT=/path/to/소스루트
DEVEYE_PASSWORD=secret
```

| 키 | 필수 | 설명 |
|---|---|---|
| `SRC_ROOT` | ✅ | 아래에 `src/` 있음. 덮어쓰기 대상 |
| `ECLIPSE_WORKSPACE` | ✅ | DialogSettings 기준 (CLI `--workspace`가 있으면 우선) |
| `DEVEYE_PASSWORD` | ✅* | dry-run 제외 필수 (`--password` 우선) |

SRID는 `.env`에 두지 않음 → FILES 헤더 `# srid.<project>:` 사용.

덮어쓰기:

```
{patch}/1_src/src/twp/...     →  {SRC_ROOT}/src/twp/...
{patch}/1_src/src/twpadm/...  →  {SRC_ROOT}/src/twpadm/...
```

즉 `{patch}/1_src/src/` 내용을 `{SRC_ROOT}/src/` 아래로 병합 복사(동일 상대경로 덮어씀). FILES에 없는 파일도 `1_src/src`에 있으면 복사됨. checkin 대상은 FILES 줄만.

## 6. `2_db` 경고 (선택 A)

`{patch}/2_db`가 존재하고 파일이 1개 이상이면 stderr/stdout에:

```
[WARN] 2_db/ detected — run DB scripts BEFORE source checkin.
  - 99_test.sql
  - 99_test_rollback.sql
```

중단하지 않음. `--dry-run`에서도 동일 경고.

## 7. FILES 양식

인코딩 UTF-8. `#` 주석. 본문: `path\tcomment`.

```
# patch: twp-patch-20261130-35
# srid.twp: 282
# srid.twpadm: 283
# path	comment
twp/main/java/geps/user/bbs/web/UserBbsCtrl.java	[282] System.out 삭제
twpadm/main/resources/egovframework/sqlmap/sql-mapper-config.xml	[283] defaultFetchSize 100
```

### 헤더 SRID (프로젝트별) — 필수

| 헤더 | 의미 |
|---|---|
| `# srid.twp: 282` | twp checkin Work SR |
| `# srid.twpadm: 283` | twpadm checkin Work SR |

**헤더 권장:** FILES에 `# srid.<projectKey>:` 적기.  
CLI `--srid-map` 있으면 헤더 대신 인정.  
코멘트 `[282]` 는 이슈 표기일 뿐 SRID로 안 씀.

### SRID 결정 + 서버 검증 (필수)

프로젝트 로그인 후, 작업 전에 프로젝트마다:

1. `list = getSCMMySRList()` (가능하면 systemId 필터). 개발중만 쓸 거면 `isDevStep()==true` 항목만 후보.
2. **헤더/CLI에 SRID 있음**
   - 목록에 없음 → `[ERROR] SRID not found in MySRList: twp=282` 중단
   - `!isDevStep()` → `[ERROR] SRID not in development step: twp=282` 중단
3. **헤더/CLI에 SRID 없음**
   - 후보 **0개** → 중단 + 안내:
     ```
     [ERROR] No development SR for project twp. Register/open an SR, then add:
       # srid.twp: <SRID>
     ```
   - 후보 **정확히 1개** → 사용자 확인 질문 (stdin y/N):
     ```
     [CONFIRM] twp has one development SR:
       SRID=282  title=...  system=...
     Use this SRID? [y/N]
     ```
     - `y`/`Y` → 그 SRID 사용 (세션 동안 / 실행에만 적용; FILES 자동 수정은 안 함)
     - 그 외 → 중단
   - 후보 **2개 이상** → 중단 + 목록 출력 + 헤더 작성 안내:
     ```
     [ERROR] Multiple development SRs for twp. Set FILES header:
       # srid.twp: <SRID>
     Candidates:
       - 282  title=...
       - 290  title=...
     ```

`--yes` / `-y` 있으면 단일 후보 확인을 자동 `y` (CI용). 기본은 반드시 물어봄.  
`--dry-run`에서도 동일 조회·확인 로직 (확인만 하고 SCM 변경 없음).

| 필드 | 규칙 |
|---|---|
| path | 프로젝트 내부 경로. 첫 세그먼트 = `twp` \| `twpadm` |
| comment | checkin 코멘트. 빈 값 = 에러 |

### 경로 매핑 (덮어쓰기 이후)

| 역할 | 값 |
|---|---|
| 프로젝트명 | path 첫 세그먼트 (`--project-map` 오버라이드) |
| 워크스페이스 로컬 파일 | `{SRC_ROOT}/src/{path}` |
| VCS path | mapping 또는 `remoteMountPoint + "/" + path` |
| COMMIT 업로드 파일 | 워크스페이스 로컬 파일 (`SRC_ROOT` 쪽, 패치 직접 아님) |

## 8. CLI

```
devhands apply --patch /Users/.../twp-patch-20261130-35
```

```
devhands apply \
  --patch <패치루트> \
  [--env .env] \
  [--workspace <eclipse-ws>] \
  [--files <FILES.txt>] \
  [--password <pw>] \
  [--srid <id>] \
  [--project-map twp=Name1,twpadm=Name2] \
  [--mode all|checkout|checkin] \
  [--skip-copy] \
  [--dry-run]
```

| 인자 | 설명 |
|---|---|
| `--patch` | 패치 루트 (필수). `1_src`, 선택 `2_db`, FILES |
| `--env` | `.env` 경로 (기본: cwd `.env`) |
| `--workspace` | `.env`의 `ECLIPSE_WORKSPACE` 보다 우선 |
| `--files` | 미지정 시 `{patch}/*-FILES.txt` 1개 자동 |
| `--skip-copy` | 덮어쓰기 생략 (이미 반영된 트리) |
| `--dry-run` | 경고·매핑·복사 예정만. LOCK/COMMIT/실제 복사 없음 |

## 9. 아키텍처

```
--patch ──▶ DbWarn ──▶ SrcOverlay(1_src→SRC_ROOT) ──▶ FilesParser
                                                         │
                         DialogSettingsReader ◀──────────┤
                                                         ▼
                                              PathMapper → DevEyeSession
                                                   LOCK / COMMIT
```

### 컴포넌트

1. **EnvConfig** — `.env` 로드
2. **DbWarn** — `2_db` 경고(계속 진행)
3. **SrcOverlay** — `1_src/src` → `SRC_ROOT/src` 복사
4. **FilesParser** — FILES.txt
5. **DialogSettingsReader** — 프로젝트 접속 정보
6. **PathMapper** — path → vcsPath + `{SRC_ROOT}/src/{path}`
7. **DevEyeSession** — LOCK/COMMIT
8. **ApplyService** — 오케스트레이션 + 리포트

### 실행 흐름 (`--mode all`)

1. `.env` 로드
2. `2_db` 있으면 경고 + SQL 목록
3. (dry-run/skip-copy 아니면) `1_src/src` → `SRC_ROOT/src` 덮어쓰기
4. FILES 파싱
5. 프로젝트별 로그인
6. 파일마다: 로컬(`SRC_ROOT`) 존재 확인 → LOCK → COMMIT(로컬 파일, srid, comment)
7. logout + 리포트. 실패 있으면 exit ≠ 0

## 10. 설정 로드 (DialogSettings)

```
{workspace}/.metadata/.plugins/com.deveye.plugin/dialog_settings.xml
```

키: `server`, `port`, `loginID`, `repositoryID`, `remoteMountPoint`, `localMountPoint`, mappings.

## 11. 의존성 / 빌드

Java **8 (1.8)** + Maven + picocli. `libs`에서 nested jar 추출해 classpath.  
언어 제약: `record` / text block / switch expression / `var` 사용 금지.

## 12. 테스트

- FilesParser / DialogSettingsReader / PathMapper 단위 테스트
- SrcOverlay: temp dirs에 복사 검증
- DbWarn: `2_db` 있을 때 메시지 포함, exit 계속
- dry-run: 복사·SCM 미호출

## 13. 성공 기준

1. `--patch`만으로 FILES 자동 찾고 `2_db` 경고 출력
2. `SRC_ROOT/src`에 패치 소스 반영
3. checkout→checkin이 파일별 코멘트와 함께 성공/실패 리포트

## 14. 결정 로그

| 결정 | 선택 |
|---|---|
| 입력 | 패치 디렉터리 (`--patch`) |
| 소스 루트 | `.env` `SRC_ROOT` |
| 덮어쓰기 | `1_src/src` → `SRC_ROOT/src` |
| `2_db` | 경고만, 계속 (A) |
| checkin 파일 | 덮어쓴 `SRC_ROOT` 쪽 |
| 프로젝트 | twp / twpadm 각각 |
| 코멘트 | 파일별 탭 구분 |
| SR | 프로젝트별 FILES 헤더 필수; MySRList 존재 + `isDevStep()` 검증 |
