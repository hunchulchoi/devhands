# DevEye 배치 Checkout / Checkin CLI 설계

날짜: 2026-11-30  
상태: 초안 (구현 전 리뷰 대기)

## 1. 목표

패치 FILES 목록을 받아 DevEye SCM에 대해 **checkout(LOCK) → checkin(COMMIT)** 을 배치 수행한다.

- 입력: `*-FILES.txt` (프로젝트 내부 경로 + 파일별 코멘트)
- 설정: Eclipse workspace의 DevEye `dialog_settings.xml` (프로젝트별)
- 프로토콜: `libs` 내 DevEye 클라이언트 JAR (`VcsClient`)
- 대상 모듈/프로젝트: `twp`, `twpadm` (각각 별도 DevEye 프로젝트)

## 2. 배경 (JAR 분석 요약)

| 개념 | 구현 |
|---|---|
| Checkout | `VcsClient.LOCK(repoId, vcsPath, "0")` — SR 미등록 |
| Checkin | `VcsClient.COMMIT(localFile, repoId, vcsPath, workSRID, false, comment)` — 파일 업로드 후 UNLOCK |
| SR 목록 | `VcsClient.getSCMMySRList()` / `getSCMMySRList(systemId)` |
| 설정 저장 | Eclipse `IDialogSettings` → workspace `.metadata/.plugins/com.deveye.plugin/dialog_settings.xml` |
| 비밀번호 | DialogSettings에 평문 없음 (`CRYPTO` 마커) → CLI에서 별도 입력 |

내장 `CommandLine`은 ADD/GET/SYNC만 지원하므로 checkout/checkin용 래퍼가 필요하다.

## 3. 범위

### 포함 (v1)

- FILES.txt 파싱 (path + comment)
- 모듈별 Eclipse/DevEye 프로젝트 설정 로드
- 패치 디렉터리의 `1_src/src/{path}` 를 업로드 소스로 사용
- checkout / checkin / all 모드
- 공통 `--srid` (없으면 `"0"`)
- 파일별 comment → COMMIT 코멘트
- 성공/실패 리포트, non-zero exit on failure

### 제외 (v1)

- 삭제 섹션 / Destroy
- `2_db`, `README.md`
- 시큐어코딩(Sparrow/BigLook/CodeRay) 연동
- DialogSettings 비밀번호 복호화
- Eclipse UI / 헤드리스 워크벤치
- SR 필수 리포에 대한 서버 정책 우회

## 4. FILES 양식

파일명 예: `twp-patch-YYYYMMDD-NN-FILES.txt`  
인코딩: UTF-8  
주석/헤더: `#`로 시작. 빈 줄 무시.

### 헤더 (선택)

```
# patch: twp-patch-20261130-35
# srid: 282
# path	comment
```

- `# srid:` 가 있으면 CLI `--srid` 기본값으로 사용 (CLI 인자가 우선).
- 코멘트 안의 `[282]` 는 이슈 표기일 뿐, SRID로 자동 파싱하지 않는다.

### 본문

구분자: **탭** (`\t`)

```
{projectRelativePath}\t{comment}
```

예시:

```
# patch: twp-patch-20261130-35
# path	comment
twp/main/java/geps/user/bbs/web/UserBbsCtrl.java	[282] System.out 삭제
twp/main/java/geps/user/mber/web/UserMypageCtrl.java	[282] 세션 확인 3곳, needLoginJson
twp/main/resources/egovframework/sqlmap/sql-mapper-config.xml	[283] defaultFetchSize 100
twpadm/main/resources/egovframework/sqlmap/sql-mapper-config.xml	[283] defaultFetchSize 100
```

| 필드 | 규칙 |
|---|---|
| path | DevEye/프로젝트 내부 경로. 첫 세그먼트 = 프로젝트명 (`twp` \| `twpadm`). `./`, `1_src/` 금지 |
| comment | checkin 코멘트. 비어 있으면 해당 줄 **에러** |

### 경로 매핑

| 역할 | 값 |
|---|---|
| 프로젝트명 | path 첫 세그먼트. `--project-map twp=실제명` 으로 오버라이드 가능 |
| VCS path | DialogSettings mapping 적용. 없으면 `remoteMountPoint + "/" + path` (중복 슬래시 정규화) |
| 패치 로컬 파일 | `{patch-dir}/1_src/src/{path}` |
| 워크스페이스 프로젝트 루트 | DialogSettings / Eclipse 프로젝트 위치 (설정 로드 시 확정) |

호환 파서(옵션): 구형 SHA 줄(`hash  ./1_src/src/{path}`)은 `./1_src/src/` 제거 후 path만 사용. comment는 별도 없으면 에러.

## 5. CLI

이름: `devhands` (또는 `deveye-batch`)

```
devhands apply \
  --workspace <eclipse-workspace> \
  --patch-dir <패치루트> \
  --files <FILES.txt> \
  --password <pw> | env DEVEYE_PASSWORD \
  [--srid <id>] \
  [--project-map twp=Name1,twpadm=Name2] \
  [--mode all|checkout|checkin] \
  [--dry-run]
```

| 인자 | 설명 |
|---|---|
| `--workspace` | Eclipse workspace. `dialog_settings.xml` 위치의 기준 |
| `--patch-dir` | `1_src/` 가 있는 패치 폴더 |
| `--files` | FILES.txt 경로 |
| `--password` | DevEye 로그인 비밀번호 (필수) |
| `--srid` | Work SR ID. 없으면 헤더 `# srid:`, 그래도 없으면 `"0"` |
| `--mode` | `all`(기본) / `checkout` / `checkin` |
| `--dry-run` | 파싱·매핑·대상만 출력, 서버 호출 없음 |

로그인 ID / host / port / repo / mount 는 DialogSettings에서 읽는다. 비밀번호만 CLI/env.

## 6. 아키텍처

```
┌─────────────┐     ┌──────────────┐     ┌─────────────────┐
│ FilesParser │────▶│ PathMapper   │────▶│ DevEyeSession   │
└─────────────┘     └──────────────┘     │  (VcsClient)    │
                           ▲             └────────┬────────┘
                           │                      │
                  ┌────────┴────────┐             ▼
                  │ DialogSettings  │      LOCK / COMMIT
                  │ Reader          │
                  └─────────────────┘
```

### 컴포넌트

1. **FilesParser** — FILES.txt → `List<{projectKey, path, comment}>`
2. **DialogSettingsReader** — 프로젝트 섹션에서 server, port, loginID, repositoryID, remoteMountPoint, localMountPoint, mappings
3. **PathMapper** — path → (eclipseProject, vcsPath, patchLocalFile)
4. **DevEyeSession** — connect/login/logout, LOCK, COMMIT 래핑 (`libs` JAR classpath)
5. **ApplyCommand** — 모드별 오케스트레이션, 리포트

### 실행 흐름 (`--mode all`)

1. FILES 파싱, 프로젝트별 그룹핑
2. 프로젝트마다 DialogSettings 로드 → 로그인
3. 파일마다:
   1. 패치 로컬 파일 존재 확인
   2. `LOCK(repoId, vcsPath, "0")`
   3. `COMMIT(patchLocalFile, repoId, vcsPath, srid, false, comment)`
4. 프로젝트 logout
5. 요약 출력. 실패 1건 이상이면 exit ≠ 0

`checkout`만: 2번까지. `checkin`만: LOCK 생략하고 COMMIT만 (이미 checkout된 전제).

### 오류 처리

- 파싱 오류(탭/빈 코멘트/잘못된 path): 즉시 중단
- 패치 파일 없음: 해당 파일 실패, 계속(또는 `--fail-fast`)
- LOCK/COMMIT SCMException: 해당 파일 실패 기록, 기본은 계속 진행
- 로그인 실패: 해당 프로젝트 전체 스킵/실패

## 7. 설정 로드 세부

경로 후보:

```
{workspace}/.metadata/.plugins/com.deveye.plugin/dialog_settings.xml
```

프로젝트 섹션 키 = Eclipse 프로젝트명 (= path 첫 세그먼트 또는 `--project-map`).

필요 키: `server`, `port`, `loginID`, `repositoryID`, `remoteMountPoint`, `localMountPoint`, (옵션) mapping sections `local`/`remote`.

비밀번호는 DialogSettings의 `crypto`/`password`를 쓰지 않고 CLI 입력만 사용한다.

## 8. 의존성 / 빌드

- Java: 실행은 8+ 권장. DevEye 클라 바이트코드는 1.6 대상
- Classpath: `libs/com.deveye.plugin_*.jar` 내부 `lib/com.deveye.client.vcs-*.jar`, `com.deveye.core-*.jar`, commons-net, commons-codec, jackson-*, slf4j, logback 등 추출 또는 fat 실행 스크립트
- 빌드: 단순 Maven/Gradle 모듈 또는 `scripts/devhands` 셸 + `java -cp`

구현 플랜에서 빌드 방식 확정.

## 9. 테스트

- FilesParser: 샘플 `twp-patch-20261130-35-FILES.txt` 파싱
- PathMapper: `twp/...` → project=`twp`, patch=`1_src/src/twp/...`
- Dry-run: 실서버 없이 매핑 검증
- (가능 시) 로컬 mock / 통합은 실서버 자격 있을 때만

## 10. 성공 기준

1. 확정 FILES 양식으로 목록을 주면 dry-run에서 twp/twpadm 매핑이 맞다
2. 실서버에서 `all` 모드로 checkout→checkin이 파일별 코멘트와 함께 반영된다
3. 실패 파일과 성공 파일이 리포트에 구분된다

## 11. 결정 로그

| 결정 | 선택 |
|---|---|
| 런타임 | 독립 Java CLI + libs JAR |
| 설정 | Eclipse DialogSettings (B) |
| 목록 | 로컬 상대 = 프로젝트 내부 path (`twp/main/...`) |
| 프로젝트 | twp / twpadm 각각 |
| 범위 | `1_src`만 |
| 코멘트 | 파일별 (탭 구분) |
| SR | checkout 없음 / checkin은 `--srid` 또는 `"0"` |
