# DevEye 6.4.0 Mock Server 가이드

`com.deveye.plugin_6.4.0.202402201427.jar` 내부의 `com.deveye.client.vcs.VcsClient`(Implicit FTPS)와 실제 네트워크 프로토콜 수준에서 호환되는 로컬/테스트용 Mock 서버입니다.

실제 DevEye 서버 없이 `devhands` CLI/GUI(`--dry-run`, `checkout`, `checkin`, `add`, SR 조회 등)를 End-to-End로 실행하거나 JUnit 통합 테스트에 임베디드 서버로 띄울 수 있습니다.

---

## 1. 실행 방법

```bat
rem 기본 GEPS 시드로 실행 (127.0.0.1:5231, Implicit FTPS)
scripts\devhands.cmd mock-server

rem 포트·시드·업로드 파일 디스크 저장 경로 지정
scripts\devhands.cmd mock-server --port 5231 --seed my-seed.json --storage-dir .\tmp-mock-storage
```

### CLI 옵션

| 옵션 | 기본값 | 설명 |
|---|---|---|
| `--host` | `127.0.0.1` | 바인드 호스트 주소 |
| `--port` | `5231` | 바인드 포트 |
| `--seed` | 내장 `default-seed.json` | JSON 시드 설정 파일 경로 |
| `--storage-dir` | (미지정) | 지정 시 `ADDFILE`/`COMMIT`으로 업로드된 파일 바이트를 `{storage-dir}/{repoId}{vcsPath}`에 저장 |
| `--keystore` | 내장 `mock-deveye.p12` | 커스텀 PKCS12(`.p12`) 또는 JKS(`.jks`) 키스토어 경로 |
| `--keystore-password` | `changeit` | 키스토어 비밀번호 |

> **TLS 인증서 참고**: `VcsClient`가 사용하는 `commons-net 3.3`의 `FTPSClient` 기본 TrustManager는 인증서 만료일만 검증하므로, 번들된 자체 서명 키스토어(`src/main/resources/devhands/mock/mock-deveye.p12`, CN=localhost, 유효기간 10년)로 클라이언트 설정 변경 없이 바로 접속됩니다.

---

## 2. 시드 설정 (JSON)

기본 시드는 [default-seed.json](file:///C:/projects/workspace/devhands/src/main/resources/devhands/mock/default-seed.json)입니다.
서버를 재시작하면 인메모리 상태가 시드 기준으로 초기화됩니다.

### 기본 시드 계정 및 리소스
- **계정**: `dev01` / `secret` (`U001`), `dev02` / `secret` (`U002`)
- **저장소**: `REPO_TWP` (`GEPS64_TWP`), `REPO_TWPADM` (`GEPS64_TWPADM`)
- **시스템 / 개발 단계 SR**:
  - `SYS_TWP` (`종합복지포털(TWP)`) → SR `282` (`U001`)
  - `SYS_TWPADM` (`종합복지포털관리자(TWPADM)`) → SR `283` (`U001`)
- **초기 등록 파일**:
  - `/geps-twp/src/main/java/geps/user/bbs/web/UserBbsCtrl.java`
  - `/geps-twpadm/src/main/resources/egovframework/sqlmap/sql-mapper-config.xml`

### 커스텀 시드 예시 (`my-seed.json`)

```json
{
  "users": [
    { "loginId": "dev01", "password": "secret", "userId": "U001", "userNm": "Developer 01" }
  ],
  "repositories": [
    { "repoId": "REPO_TWP", "repoName": "GEPS64_TWP" }
  ],
  "systems": [
    { "systemId": "SYS_TWP", "systemNm": "종합복지포털(TWP)", "repoId": "REPO_TWP", "objPath": "/geps-twp" }
  ],
  "srs": [
    { "srId": "282", "title": "[TWP] 개발 SR", "systemId": "SYS_TWP", "systemNm": "종합복지포털(TWP)", "devUserId": "U001", "devStep": true }
  ],
  "files": [
    { "repoId": "REPO_TWP", "vcsPath": "/geps-twp/src/main/java/geps/user/bbs/web/UserBbsCtrl.java", "content": "public class UserBbsCtrl {}\n" }
  ]
}
```

---

## 3. `devhands` 로컬 E2E 연동 예시

1. 테스트용 Eclipse workspace의 `{WORKSPACE}/.metadata/.plugins/com.deveye.plugin/dialog_settings.xml`에서 서버를 Mock 서버로 지정합니다:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<section name="Workbench">
  <section name="twp">
    <item key="server" value="127.0.0.1"/>
    <item key="port" value="5231"/>
    <item key="loginID" value="dev01"/>
    <item key="repositoryID" value="REPO_TWP"/>
    <item key="remoteMountPoint" value="/geps-twp"/>
    <item key="localMountPoint" value="/src"/>
  </section>
</section>
```

2. 터미널 1에서 Mock 서버 실행:

```bat
scripts\devhands.cmd mock-server --port 5231 --storage-dir .\tmp-mock-storage
```

3. 터미널 2에서 `devhands` 적용 테스트:

```bat
scripts\devhands.cmd apply --patch C:\path\to\sample-patch --password secret --dry-run
scripts\devhands.cmd apply --patch C:\path\to\sample-patch --password secret --yes
```

---

## 4. 지원 프로토콜 및 에러 코드

- **전송**: Implicit FTPS (`SSLServerSocket`, UTF-8 제어 채널 + `PASV` TLS 데이터 채널)
- **제어/데이터 명령**:

| 명령 | 채널 | 용도 |
|---|---|---|
| `USER` | Control | 로그인 (`200 <UserInfo JSON>`) |
| `TYPE` / `PBSZ` / `PROT` / `PASV` / `NOOP` / `QUIT` / `LOGOUT` | Control | FTPS 세션 및 패시브 데이터 채널 제어 |
| `RESINFO` | Control | 파일/디렉터리 존재 및 메타데이터 조회 |
| `ADDDIR` | Control | 디렉터리 생성 (`objType=0`) |
| `LOCK` / `UNLOCK` | Control | 체크아웃 잠금 / 잠금 해제 |
| `ADDFILE` / `COMMIT` | Data (Upload) | 신규 파일 추가 / 수정 커밋 (Base64 UTF-8 커멘트 디코딩) |
| `MYSYSLIST` / `MYSRLIST` | Data (Download) | 시스템 목록 / 내 SR 목록 JSON 조회 |
| `REPOINFO` | Control | 저장소 목록 조회 |
| `RESLIST` | Data (Download) | 경로 하위 객체 목록 조회 |
| `GET` | Data (Download) | 파일 바이트 다운로드 |

- **에러 코드**:
  - `510` (`CommandSyntaxError`): 잘못된 명령/인자
  - `530` (`UserLoginInvalidError`): 로그인 실패 또는 미인증 상태
  - `630` (`ObjectNotRegistError`): 미등록 파일/경로
  - `631` (`ObjectAlreadyRegistError`): 이미 등록된 파일/디렉터리
  - `632` (`ObjectAlreadyLockedError`): 본인에 의해 이미 잠금됨
  - `633` (`ObjectNotLockedError`): 잠금되지 않은 객체에 커밋/언락 시도
  - `634` (`ObjectOthersLockedError`): 다른 사용자에 의해 잠금됨

---

## 5. JUnit 테스트에서 임베디드 사용

포트 `0`으로 시작하면 OS가 빈 포트를 자동 할당합니다 ([MockDevEyeServerTest.java](file:///C:/projects/workspace/devhands/src/test/java/devhands/mock/MockDevEyeServerTest.java) 참고):

```java
try (MockDevEyeServer server = MockDevEyeServer.createDefault(0)) {
  server.start();
  ProjectConfig cfg = new ProjectConfig(
      "twp", server.getHost(), server.getPort(),
      "dev01", "REPO_TWP", "/geps-twp", "/src", Collections.emptyList());

  try (DevEyeSession session = DevEyeSession.open(cfg, "secret")) {
    session.checkout("/geps-twp/src/main/java/geps/user/bbs/web/UserBbsCtrl.java");
    // ...
  }
}
```
