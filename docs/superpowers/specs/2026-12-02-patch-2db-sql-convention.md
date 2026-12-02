# 패치 `2_db/` SQL 규약 (egg / DevHands)

날짜: 2026-12-02  
대상: 패치 egg를 만들 때 `2_db/`에 넣을 SQL을 작성·검증하는 AI/사람  
목적: 개발 DB 자동 적용 + 이후 **운영 DB 반영 버튼**(수동)에서 같은 파일을 재사용

---

## 1. 디렉터리 레이아웃

패치(또는 egg 루트) 안:

```
twp-patch-YYYYMMDD-NN/
├── 1_src/src/...
├── 2_db/
│   ├── <id>_<shortname>.ddl.sql
│   ├── <id>_<shortname>.verify.sql
│   └── <id>_<shortname>.rollback.sql
└── *-FILES.txt
```

- `<id>`: 패치/이슈 번호 접두 (예: `65`, `SCM2612-00024` 짧게 `65`)
- `<shortname>`: 영문/숫자/`_` (예: `tcamp_add_rsvt`)
- **세트가 항상 3개**: `ddl` / `verify` / `rollback` 같은 `<id>_<shortname>` 공유
- 여러 변경이면 세트 여러 개. 적용 순서 = 파일명 정렬 오름차순

예:

```
2_db/
  65_tcamp_add_rsvt.ddl.sql
  65_tcamp_add_rsvt.verify.sql
  65_tcamp_add_rsvt.rollback.sql
  66_foo_bar.ddl.sql
  66_foo_bar.verify.sql
  66_foo_bar.rollback.sql
```

---

## 2. 파일 역할

| 접미사 | 역할 | 언제 실행 |
|---|---|---|
| `.ddl.sql` | 스키마/데이터 변경 (DDL/DML) | verify가 **아직 실패할 때만**. 개발 자동 / 운영은 버튼 |
| `.verify.sql` | “이미 반영됐는가” 검사. **실패 가능하게** 작성 | **ddl 전**에 먼저 실행. 통과하면 ddl 스킵=성공. ddl 후에도 다시 실행 |
| `.rollback.sql` | ddl을 되돌림 | ddl 후 verify 실패 시. 운영 반영 실패 시에도 동일 |

### 세트당 실행 순서 (필수)

```
1) verify
2) verify 통과 → 이미 적용됨. ddl 생략. 세트 성공 (SKIPPED/ALREADY)
3) verify 실패 → ddl 실행
4) verify 다시 실행
5) 통과 → 세트 성공
6) 실패 → 실패. rollback 제안/실행
```

같은 패치를 두 번 돌려도 안전(멱등). verify만으로 “이미 있음”을 판정하므로 verify는 **ddl 적용 후에만 통과**하도록 쓸 것.  
(부분 적용 상태면 verify 한 번 더 돌리거나 수동 개입.)

**운영 JDBC는 properties에만 두고 자동 실행하지 않는다.** 운영은 GUI 버튼 + 이중 확인 후에만. 운영 버튼도 **같은 verify→ddl→verify** 순서.

---

## 3. 작성 규칙 (Claude에게 줄 때 그대로)

### 공통
1. 타깃 DB 방언은 **Oracle**. Oracle SQL/PL·SQL만 쓸 것. (PostgreSQL 문법 금지)
2. 문장 끝 `;`. SQL*Plus 전용 명령(`/` 단독 줄, `WHENEVER`, `SET`)은 러너가 지원하는 범위만 — **기본은 JDBC로 세미콜론 분리 실행**. 복잡한 PL/SQL은 `BEGIN ... END;` 블록 하나.
3. 트랜잭션: Oracle에서 **DDL은 암묵 커밋**. DML만 `COMMIT`/`ROLLBACK` 의미 있음. ddl 파일에 불필요한 `COMMIT` 남발 말 것.
4. **멱등(idempotent) 선호**: 두 번 돌려도 깨지지 않게  
   - 컬럼 추가: `ALTER TABLE ... ADD (...)` 를 PL/SQL에서 `DUP_COLUMN`/`ORA-01430` 무시  
   - 테이블 생성: 존재 시 스킵하는 PL/SQL  
   - 데이터: `MERGE` 또는 `INSERT WHERE NOT EXISTS`
5. 환경 고유 값(서버명, 절대경로) 금지. 스키마/테이블만. 스키마는 필요 시 명시, 기본은 접속 유저 스키마.
6. 비밀번호·시크릿 SQL에 넣지 말 것.
7. 주석은 `--` 한 줄. 파일 상단에 목적 1~3줄.

### `.ddl.sql`
- 변경의 **정방향**만. DROP 후 재생성은 데이터 손실 위험 있으면 명시.
- 인덱스/제약/코멘트 포함해 “이 패치가 원하는 최종 상태”에 가깝게.
- 대량 `UPDATE`/`DELETE`는 WHERE 필수. 전표 전체 삭제 금지.

### `.verify.sql`
- **성공 시**: 모든 검사가 통과 (행이 기대와 일치, 또는 `SELECT`가 기대 건수).
- DevHands 실행기는 대략 다음을 가정한다 (구현 시 확정):
  - verify 스크립트는 하나 이상의 검사 쿼리를 실행한다.
  - **권장 패턴**: 실패해야 할 조건을 `SELECT`로 찾고, 결과 행이 **1개 이상이면 실패**  
    또는 마지막에  
    `SELECT CASE WHEN <ok> THEN 1 ELSE 1/0 END AS ok;` 처럼 실패 시 에러.
- **추천 패턴 (명확)**:

```sql
-- 기대: 컬럼 존재 (Oracle)
SELECT 1
FROM user_tab_columns
WHERE table_name = 'TCAMP_RSVT'
  AND column_name = 'ADD_RSVT_YN';

-- 위 SELECT가 0행이면 실패로 처리하게 러너가 검사한다.
-- (러너 계약: verify의 각 "assert select"는 최소 1행)
-- Oracle 식별자는 미인용 시 대문자로 저장됨에 맞출 것.
```

작성 시 Claude는 **“verify의 각 검사 SELECT는 성공 시 반드시 1행 이상”** 으로 맞출 것.  
실패 케이스용 SELECT(있으면 안 되는 것)는 쓰지 말고, 긍정 검사만 넣을 것.

### `.rollback.sql`
- ddl의 역순으로 되돌리기.
- 컬럼 추가 → `ALTER TABLE ... DROP COLUMN ...` (없으면 ORA 무시 PL/SQL)
- 테이블 추가 → `DROP TABLE ...` (데이터 손실 주석 필수; 없으면 무시)
- 데이터 INSERT → 같은 키로 DELETE
- **완벽한 롤백이 불가능하면** 파일 상단에 `WARNING: 부분 롤백만 가능. ...` 쓰고, 가능한 범위만 작성.

---

## 4. Claude에게 줄 프롬프트 템플릿

아래를 복사해 요구사항만 채운다.

```
GEPS/Oracle 패치용 2_db SQL 3종을 만들어라.

패치 id/shortname: <예: 65_tcamp_add_rsvt>
변경 요약:
- <테이블/컬럼/제약 무엇을 왜 바꾸는지>

규칙:
- 파일명:
  - 2_db/<id>_<shortname>.ddl.sql
  - 2_db/<id>_<shortname>.verify.sql
  - 2_db/<id>_<shortname>.rollback.sql
- Oracle SQL/PL·SQL만. PostgreSQL 문법 금지
- 멱등 가능한 한 지킬 것 (ORA-01430 등 무시 PL/SQL)
- verify: user_tab_columns 등, 성공 시 각 검사 SELECT 1행 이상, 식별자 대문자
- verify는 ddl 적용 전에는 실패, 적용 후에는 성공해야 함
  (러너가 ddl 전에 verify 돌려 이미 있으면 스킵)
- rollback: ddl 역순, 불가능하면 WARNING 주석
- 시크릿/환경 고유 경로 넣지 말 것
- 각 파일 상단에 목적 주석

산출물: 위 3개 파일 전체 내용만.
```

---

## 5. DevHands 실행 계약 (구현 참고)

1. **개발 DB** (`DB_DEV_*` in `devhands.properties`): egg/패치 apply 시  
   정렬된 각 세트에 대해 **`verify` → (필요 시) `ddl` → `verify`**.  
   - 첫 verify 통과 = 이미 있음 → 성공(스킵)  
   - ddl 후 verify 실패 → apply 중단, `rollback` 확인
2. **운영 DB** (`DB_PROD_*`): 자동 실행 없음. GUI 「운영 DB 반영」만. 이중 확인 후 **동일 순서**.
3. SQL 러너는 JDBC, 개발/운영 URL을 섞지 않는 API로 분리.

---

## 6. 체크리스트 (작성 후)

- [ ] 세 파일 이름 prefix 동일
- [ ] ddl만으로 의도한 스키마 도달
- [ ] verify가 ddl 없이 돌리면 실패하고, ddl 후 돌리면 성공 (이미-있음 판정)
- [ ] 같은 세트 두 번: 두 번째는 첫 verify 통과로 스킵 가능
- [ ] rollback 후 다시 ddl 가능(가능하면)
- [ ] 운영/개발 URL·계정 SQL에 없음
