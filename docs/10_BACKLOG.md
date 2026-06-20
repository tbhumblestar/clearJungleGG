# 10_BACKLOG.md (후속 작업 목록)

> Phase 1, 2 구현 이후 진행할 후속 작업 항목들을 정리합니다.

---

## [BACKLOG-001] Trending 태그 기능
* **카테고리:** 프론트엔드
* **위치:** 메인 페이지 > 검색창 하단
* **설명:** 인기 검색 챔피언 태그를 표시하여 빠른 접근을 제공하는 기능.
  * 디자인 HTML에는 `Trending: 리신, 니달리, 그레이브즈` 태그가 검색창 하단에 존재함.
  * 현재 API 스펙에 trending 데이터를 내려주는 엔드포인트/필드가 없음.
* **필요 작업:**
  1. API 스펙에 trending 데이터 추가 (별도 엔드포인트 or 기존 API 1 응답에 포함)
  2. 프론트엔드에 `TrendingTags` 컴포넌트 구현
  3. 태그 클릭 시 해당 챔피언 검색 or 상세 페이지로 이동
* **디자인 참고:** `design/jungle_clear_design/메인페이지/code.html` 61~66번 라인

---

## [BACKLOG-002] 영상 조회수(Views) 표기
* **카테고리:** 프론트엔드 / 백엔드
* **위치:** 상세 페이지 > Video Player 하단
* **설명:** 현재 재생 중인 영상의 조회수를 Video Player 하단에 표기하는 기능.
  * 디자인 HTML에는 `14.2k views`로 표기됨.
  * 현재 API 2의 `videos` 배열에 `views` 필드가 없음.
* **필요 작업:**
  1. API 2의 videos 배열 각 아이템에 `views` (Number) 필드 추가
  2. 프론트엔드에서 views 포매팅 (예: 14200 → "14.2k") 및 표기
  3. YouTube Data API 연동 or 자체 집계 방식 결정
* **디자인 참고:** `design/jungle_clear_design/상세페이지/code.html` 108~111번 라인

---

## [BACKLOG-003] 챔피언 그리드 정렬 필터
* **카테고리:** 프론트엔드
* **위치:** 메인 페이지 > 인기 챔피언 영상 섹션 우측 상단
* **설명:** `All Tiers` / `Clear Speed` / `Win Rate` 필터로 챔피언 카드 정렬 변경.
  * 디자인 HTML에 UI 존재함.
  * API 1에 `sort`, `tier` 쿼리 파라미터 이미 정의됨.
* **필요 작업:**
  1. 필터 버튼 UI 구현 (디자인 참고)
  2. 필터 선택 시 mock 데이터 정렬 로직 구현
  3. 추후 API 연동 시 쿼리 파라미터 전달
* **디자인 참고:** `design/jungle_clear_design/메인페이지/code.html` 72~79번 라인

---

## [BACKLOG-004] 리더보드 패치/지역 필터
* **카테고리:** 프론트엔드
* **위치:** 상세 페이지 > Jungle Speedrun Leaderboards 우측 상단
* **설명:** 패치 버전 필터(예: `v14.5`) 및 `Global` 버튼으로 리더보드 필터링.
  * 디자인 HTML에 UI 존재함.
  * API 2에 `patch`, `region` 쿼리 파라미터 이미 정의됨.
* **필요 작업:**
  1. 필터 버튼 UI 구현 (디자인 참고)
  2. 필터 선택 시 데이터 재조회 로직
* **디자인 참고:** `design/jungle_clear_design/상세페이지/code.html` 118~121번 라인

---

## [BACKLOG-005] 마스터 티어 수집 대상 확장 **(필수)**
* **카테고리:** 백엔드 / 데이터 파이프라인
* **설명:** 현재 수집 대상은 그랜드마스터/챌린저(약 1,000명)로 한정. Rate Limit 여유가 확인되면 마스터 티어까지 확장하여 데이터 풀을 넓힌다.
* **전제 조건:**
  1. Phase 2 구현 완료 후 Test Key 기준 API 호출량 측정 및 Rate Limit 여유 확인.
  2. 또는 Riot에서 Production Key 발급 후 실서비스 환경에서 테스트.
* **필요 작업:**
  1. 마스터 티어 포함 시 예상 API 호출량 산정
  2. Rate Limit 내에서 소화 가능한지 검증
  3. 수집 대상 티어 설정을 환경 변수 또는 설정값으로 분리
* **관련 문서:** `1_PRD.md` 섹션 3 (현재 "그랜드마스터/챌린저"로 명시)

---

## [BACKLOG-006] 리더보드 팀/시작위치별 분리 표시 **(필수)**
* **카테고리:** 프론트엔드 / 기획
* **설명:** 백엔드 DB에는 `[팀(레드/블루) + 시작위치 + 챔피언 + 패치버전]` 복합 키로 기록이 저장된다. 프론트엔드 리더보드에서 이 데이터를 어떻게 보여줄지 결정이 필요하다.
* **선택지:**
  1. 팀/시작위치별로 탭 또는 필터로 분리하여 보여준다.
  2. 통합 랭킹으로 보여주되 팀/시작위치를 라벨로 표기한다.
  3. 가장 빠른 기록만 보여주고 팀/시작위치는 부가 정보로 표시한다.
* **필요 작업:**
  1. UX 방향 결정
  2. PRD 및 API 스펙(`2_API_SPEC.md`)에 `team`, `startPosition` 필드 반영
  3. 프론트엔드 리더보드 UI 수정

---

## [BACKLOG-007] 신기록 발견 시 실시간 알림
* **카테고리:** 백엔드 / 운영
* **설명:** 배치가 신기록을 발견했을 때 관리자에게 즉시 알림을 보내는 체계. 현재는 배치 주기가 매일이므로 패치 직전 신기록 발견 시 녹화 기회를 놓칠 수 있음.
* **선택지:**
  1. Slack/Discord webhook으로 신기록 알림
  2. 배치 주기를 매일 → 매 N시간으로 단축
  3. 패치 전날에만 배치 주기를 높이는 방식
* **필요 작업:**
  1. 알림 채널 및 방식 결정
  2. 배치에 알림 발송 로직 추가

---

## ~~[BACKLOG-008] 선별 영상에 룬/소환사 주문 정보 제공~~ → Phase 2 핵심으로 승격
> Phase 2에서 `jungle_match_record`에 룬/소환사 주문을 경기별로 수집한다. `9_DATA_STRATEGY.md` DS-2, DS-3 참고.

---

## [BACKLOG-009] 스킬 오더(스킬 레벨업 순서) 수집
* **카테고리:** 백엔드 / 데이터 파이프라인
* **설명:** Timeline API(API-H)의 `SKILL_LEVEL_UP` 이벤트에서 스킬 레벨업 순서를 추출할 수 있다. 챔피언별 인기 스킬 오더를 제공하면 유저에게 유용한 정보가 된다.
* **데이터 소스:** `SKILL_LEVEL_UP` 이벤트 — `participantId`, `skillSlot`(1~4), `levelUpType`
* **필요 작업:**
  1. `jungle_match_record`에 `skill_order` 컬럼 추가 (JSON 배열)
  2. 챔피언별 인기 스킬 오더 집계 로직 구현
  3. API 스펙 및 프론트엔드 UI 설계

---

## [BACKLOG-010] 아이템 빌드 수집
* **카테고리:** 백엔드 / 데이터 파이프라인
* **설명:** Timeline API(API-H)의 `ITEM_PURCHASED` 이벤트에서 아이템 구매 순서를 추출할 수 있다. 챔피언별 인기 빌드 경로를 제공하면 유저에게 유용한 정보가 된다.
* **데이터 소스:** `ITEM_PURCHASED` 이벤트 — `participantId`, `itemId`, `timestamp`
* **필요 작업:**
  1. `jungle_match_record`에 `item_build` 컬럼 추가 (JSON 배열)
  2. 챔피언별 인기 빌드 경로 집계 로직 구현
  3. Item 메타데이터 캐싱 (Data Dragon `item.json`)
  4. API 스펙 및 프론트엔드 UI 설계

---

## [BACKLOG-011] 티어 승급 축하 연출
* **카테고리:** 프론트엔드 / 백엔드
* **설명:** 유저의 티어가 상승했을 때, 해당 유저가 가장 많이 사용한 챔피언이 등장하여 티어 엠블럼을 새 티어 색으로 칠해주는 축하 애니메이션을 보여준다.
  * 예시: 브론즈 → 골드 승급 시, 니달리(모스트 챔피언)가 등장해서 브론즈 엠블럼을 금색으로 칠해 골드 엠블럼으로 바꿔주는 연출.
* **필요 작업:**
  1. 티어 변동 감지 로직 (이전 티어 vs 현재 티어 비교)
  2. 유저별 모스트 챔피언 조회 API
  3. 챔피언이 티어 엠블럼을 칠하는 축하 애니메이션 구현
  4. 티어별 색상 매핑 (아이언→회색, 브론즈→갈색, 실버→은색, 골드→금색, …)

---

## [BACKLOG-012] schema.sql에 pipeline_run_log 반영 **(개발자 직접)**
* **카테고리:** 백엔드 / DB 스키마
* **출처:** 코드 재검토 P1-5 (`11_CODE_REVIEW_2026-06.md`)
* **설명:** `PipelineRunLog` 엔티티와 테스트 스키마(`src/test/resources/schema.sql:73`)에는 있으나 운영 SSOT인 `backend/sql/schema.sql`(6개 테이블)에는 `pipeline_run_log`가 없다. 운영 DB에는 수동 생성되어 있어 동작하지만, schema.sql만으로는 환경 재현이 불가능하다.
* **필요 작업:**
  1. 개발자가 직접 `backend/sql/schema.sql`에 `pipeline_run_log` DDL 추가 (CLAUDE.md 규칙상 DDL/SQL은 개발자 수행)
  2. `target_date` 인덱스 포함 권장 (`findByTargetDateOrderByStartedAtDesc` 사용 중)

---

## [BACKLOG-013] 순수성 기준 강화 이전 데이터 재검증 결정
* **카테고리:** 백엔드 / 데이터 정합성
* **출처:** 코드 재검토 P1-1 (`11_CODE_REVIEW_2026-06.md`)
* **설명:** 순수성 검증을 "4레벨 직후 프레임 + 동시 타임스탬프 킬 포함"으로 강화하기 이전에 적재된 `pure_fullcamp_clear_record`에는 느슨한 기준을 통과한 오염 기록이 섞여 있을 수 있다. 리더보드 품질에 직접 영향.
* **필요 작업:**
  1. 영향 범위 파악 (강화 이전 적재 기록 건수/기간)
  2. 과거 일자 재실행으로 재검증할지, 기존 데이터를 유지할지 결정
  3. 재실행 시 — 복구 경로(startPosition 미기록 재분석)와 별개로 기존 클리어 기록 정리 방식 검토

---

## [BACKLOG-014] jsonb 컬럼 @JdbcTypeCode 명시
* **카테고리:** 백엔드 / DB
* **출처:** 코드 재검토 P2-7 (`11_CODE_REVIEW_2026-06.md`)
* **설명:** `Champion.championHistory`, `JungleMatchRecord.runes`/`bannedChampions`가 `columnDefinition = "jsonb"` + String 타입인데 `@JdbcTypeCode(SqlTypes.JSON)`이 없다. 동작이 `DB_URL`의 `stringtype=unspecified` 파라미터에 숨어 의존할 가능성이 있어, URL 교체 시 INSERT가 전부 깨질 위험.
* **주의:** 테스트 H2 스키마가 json 컬럼을 TEXT로 정의 중이라 어노테이션 추가 시 테스트 호환성이 깨질 수 있음. 운영 `DB_URL`의 `stringtype` 확인 후 테스트 스키마와 함께 전환해야 함.

---

## [BACKLOG-015] 코드 재검토 P3 잔여 항목
* **카테고리:** 프론트엔드 / 문서 / 인프라
* **출처:** 코드 재검토 P3 (`11_CODE_REVIEW_2026-06.md`)
* **설명:** 우선순위 낮은 잔여 정리 항목 모음.
* **필요 작업:**
  1. (프론트) `next/font/google`로 폰트 전환 — 현재 `layout.tsx` `<link>` 직접 로드(lint 경고 2건), 시각 회귀 위험 있어 확인 필요
  2. (프론트) GNB의 Champions/Leaderboards가 모두 `href="/"` — Leaderboards 미구현이면 숨김/비활성, 제품 결정 필요
  3. (문서) `5_DEPLOYMENT_ARCHITECTURE.md`의 "Ubuntu 26.04" 표기 — 실제 EC2 OS 확인 후 정정
  4. (문서) `8_LOL_DOMAIN_KNOWLEDGE.md`의 "돌거인"/"돌거북" 중복 의심 — 도메인 사실 확인 후 정리
