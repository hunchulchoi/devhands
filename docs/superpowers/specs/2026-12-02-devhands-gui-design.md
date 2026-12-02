# DevHands GUI + properties 설계

날짜: 2026-12-02  
상태: 초안 (합의 중)

관련: `2026-12-02-patch-2db-sql-convention.md` (2_db SQL)

---

## 1. 목표

Swing GUI:
1. 시작 시 `devhands.properties` 로드·점검 → 문제 있으면 **경고** (앱은 가능하면 계속)
2. egg/zip/패치 폴더 드롭 → 풀기 → **개발 DB**에 verify→ddl→verify → DevEye apply
3. 나중에 **「운영 DB 반영」** 버튼 (이중 확인)

---

## 2. 설정 파일

경로 (우선순위):
1. `./devhands.properties` (실행 cwd)
2. GUI “설정 열기”로 고른 경로 (기억: 같은 디렉터리 `devhands.properties.location` 또는 Preferences)

`.env`는 더 이상 기본 아님. (이관 기간에만 읽기 폴백 가능)

예시 키:

```properties
ECLIPSE_WORKSPACE=C:\\...\\workspace-egov
SRC_ROOT_TWP=...
SRC_ROOT_TWPADM=...
# 선택: 공통 SRC_ROOT=...

DEVEYE_PASSWORD=ENC(...)

DB_DEV_URL=jdbc:oracle:thin:@//host:1521/SERVICE
DB_DEV_USER=...
DB_DEV_PASSWORD=ENC(...)

DB_PROD_URL=jdbc:oracle:thin:@//host:1521/SERVICE
DB_PROD_USER=...
DB_PROD_PASSWORD=ENC(...)

# 선택
ALZIP_PATH=C:\\Program Files\\ESTsoft\\ALZip\\ALZipCon.exe
```

비밀번호: `ENC(...)` — Windows DPAPI로 감싼 AES. 평문 저장 UI에서 “저장” 시 암호화.

---

## 3. 시작 로딩 점검 (Startup Health Check)

앱 기동(또는 설정 Reload) 시 **전부 점검**하고 결과를 상태 패널/다이얼로그에 표시.

| 등급 | 의미 | UI |
|---|---|---|
| OK | 통과 | 초록 |
| WARN | 없어도 apply 일부는 가능 / 나중에 필요 | 노랑 경고 |
| ERROR | 핵심 기능 불가 | 빨강. 해당 버튼 비활성 |

### 3.1 파일·경로

| 검사 | 없으면 | 등급 |
|---|---|---|
| properties 파일 자체 | 샘플 생성 안내 + 설정 마법사 | ERROR |
| `ECLIPSE_WORKSPACE` 존재·디렉터리 | DialogSettings 로드 불가 | ERROR |
| workspace 안 DevEye `dialog_settings.xml` | 경로 안내 | ERROR |
| `SRC_ROOT` 또는 `SRC_ROOT_<KEY>` 존재 | 해당 프로젝트 overlay 불가 | WARN/ERROR (키 하나라도 있으면 WARN per missing) |
| `ALZIP_PATH` (egg용) | egg 드롭 불가, zip/폴더는 가능 | WARN |

경로가 파일이면 ERROR, 상대경로면 cwd 기준 resolve 후 검사.

### 3.2 비밀·복호화

| 검사 | 결과 |
|---|---|
| `DEVEYE_PASSWORD` 없음/복호화 실패 | WARN — apply 시 입력 다이얼로그 |
| `DB_DEV_PASSWORD` 복호화 실패 | WARN — 개발 DDL 비활성 |
| `DB_PROD_*` 비었거나 복호화 실패 | WARN — 「운영 DB 반영」비활성 |

### 3.3 DB 접속 (JDBC ping)

| 검사 | 방법 | 등급 |
|---|---|---|
| 개발 DB | `DriverManager` + `Connection.isValid(timeout)` 또는 `SELECT 1` | 실패=WARN (DDL 비활성, 소스 apply는 가능) |
| 운영 DB | 동일 ping | 실패=WARN (운영 버튼만 비활성) |

- 타임아웃 짧게 (3~5초). UI 스레드 금지 → SwingWorker.
- URL/USER 없는데 PASSWORD만 있으면 WARN “DB_DEV 미설정”.

### 3.4 DevEye (선택, 무거우면 생략 가능)

기동 시 **필수는 아님**. “연결 테스트” 버튼으로:
- 로그인 시도 (암호 복호화 후)
- 실패 시 WARN

기본 기동 점검은 **경로 + properties 키 + DB ping**까지.

### 3.5 UI 표현

- 상단/사이드 **점검 목록**: 항목별 OK/WARN/ERROR + 짧은 메시지 (“경로 없음: …”)
- ERROR/WARN 있으면 기동 직후 **요약 경고 다이얼로그** 한 번 (다시 보지 않기 체크 선택)
- 드롭존은 ERROR가 DevEye 필수 경로를 막지 않는 한 활성.  
  - workspace ERROR → apply 비활성  
  - DB_DEV WARN → DDL 스킵하고 소스만? **기본: DDL 단계 스킵 + 경고 로그**, 소스 apply는 진행 가능 여부 설정 가능. **추천: DB_DEV 실패 시 사용자에게 “DB 없이 소스만?” 확인**

---

## 4. GUI 본 흐름 (요약)

1. Health check
2. 드롭 egg → ALZip 풀기 / zip / 폴더
3. `2_db` 세트: **verify → (실패 시) ddl → verify** on **DEV only**
4. SRID 확인 다이얼로그
5. DevEye checkout → overlay → checkin
6. 성공 후 「운영 DB 반영」활성화 → 이중 확인 → 같은 SQL on PROD

---

## 5. 비범위 (이 스펙)

- 운영 DB 자동 실행
- `.env` 신규 작성 (읽기 폴백만 가능)
- egg 생성기 UI (별도; SQL 규약은 다른 문서)

---

## 6. 결정 로그

| 결정 | 선택 |
|---|---|
| 설정 파일명 | `devhands.properties` |
| 암호 저장 | ENC + DPAPI |
| 개발 DDL | apply 시 자동, verify 먼저 |
| 운영 DDL | 버튼만 |
| 기동 점검 | 경로 + ENC + DB ping, 문제 시 경고 |
| ALZip | egg 추출; 없으면 WARN |
