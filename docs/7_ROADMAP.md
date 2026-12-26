# 7_ROADMAP.md (JungleClear.gg 로드맵)

## 현재 단계: Phase 2 완료, Phase 3 녹화 방식 검증 준비

---

## Phase 1 — 영상 서빙 웹사이트 구축
유저가 직접 방문하여 챔피언별 정글링 영상을 탐색하고 시청할 수 있는 웹사이트를 완성한다.

**핵심 결과물:**
- 메인 페이지: 챔피언 검색 + 인기 챔피언 그리드
- 상세 페이지: 챔피언 메타 정보 + 영상 리더보드
- Vercel 배포를 통한 실서비스 접근 가능

**현재 상태:**
- ✅ 프론트엔드 구현 완료 (Mock 데이터 기반, 35개 챔피언 + 실제 YouTube 영상)
- ✅ Vercel 배포 준비 완료
- ⬜ 백엔드 API 연동 (현재 Mock → 추후 실데이터 전환)

---

## Phase 2 — 데이터 수집 및 정제
백엔드에서 Riot API를 활용하여 천상계 정글 경기 데이터를 자동으로 수집하고 정제한다.

**핵심 결과물:**
- 매치 데이터 수집 파이프라인 (League API → Match-V5 API → Timeline API)
- 정글 매치 원천 데이터 구축 (`jungle_match_record` — SSOT)
- 챔피언별 통계 산출 (승률, 픽률, 밴률)
- 챔피언 간 상성 데이터 구축 (정글 매치업 승률)
- 경기별 룬/소환사 주문 수집
- 순수성 검증 기반 풀캠프 클리어 기록 추출 (`pure_fullcamp_clear_record`) -> 녹화 후보군으로 사용

**세부 진행 상황:**
- ✅ Spring Boot 초기 세팅 (Kotlin/WebFlux/JPA, Supabase 연동)
- ✅ DB 스키마 SQL 작성 (6개 테이블)
- ✅ Riot API 클라이언트 (WebClient + Rate Limiter + 429 Retry)
- ✅ Step 0: 챔피언 동기화 (Data Dragon → champion 테이블)
- ✅ Step 1: 유저 풀 수집 (챌린저 + 그랜드마스터 ~1,000명)
- ✅ Step 2: 매치 ID 수집 (puuid별 매치 목록, DB 중복 제거)
- ✅ Step 3: 매치 상세 처리 (정글러 추출 → jungle_match_record 저장)
- ✅ Step 4: 타임라인 분석 (시작 위치, 순수성 검증 → pure_fullcamp_clear_record 저장)
- ✅ Step 5: 통계 집계 (champion_stats, champion_matchup, champion_clear_stats 갱신)
- ✅ 수동 트리거 엔드포인트 (`POST /api/v1/pipeline/run?date=`)
- ✅ 스케줄러 (매일 01시 KST 자동 실행)
- ✅ 단위 테스트 + 통합 테스트 (MockWebServer + H2)
- ✅ 실데이터 파이프라인 검증 완료 (2026-04-25)
- ✅ EC2 배포 완료 — GitHub Actions CI/CD + Self-Hosted Runner (2026-05-23)
- ✅ 파이프라인 실행 로깅 (`pipeline_run_log` 테이블, 날짜/패치/결과 기록) (2026-05-23)
- ✅ `ddl-auto: validate` 적용 — Hibernate 자동 DDL 차단 (2026-05-23)
- ✅ Admin API — Riot API 키 유효성 검증 / 런타임 교체 (`X-Admin-Key` 인증) (2026-05-23)
- ✅ 파이프라인 상태 조회 API (`GET /api/v1/pipeline/status?date=`) (2026-05-23)
- ✅ Swagger UI 적용 — springdoc-openapi 3.0.3, 프로덕션 비활성화 / 로컬 전용 (2026-05-24)
- ✅ 어드민 페이지 — 정적 HTML + X-Admin-Key sessionStorage 방식 (월별 캘린더, 실행 이력, Riot API 키 관리) (2026-05-24)
- ✅ Discord 웹훅 알림 — 파이프라인 스텝별 시작/완료 알림 + CI/CD 배포 알림 (2026-05-24)
- ✅ PipelineJobManager — 비동기 실행 + 단일 실행 보장 + 대기 큐(최대 5) + 실시간 진행 상태 추적 (2026-05-24)
- ✅ 어드민 페이지 개선 — 새로고침 TDZ 버그 수정, 작업 현황(실행 중+대기 큐) 상시 표시, 캘린더 패치버전 표시, lastLog 실시간 표시 (2026-05-25)
- ✅ 전면 코드 재검토 — 발견사항 P0 1건/P1 7건 등을 `11_CODE_REVIEW_2026-06.md`에 정리 (2026-06-12)
- ✅ 재검토 발견사항 일괄 수정 — 배포 게이트+중단 복구 경로, 순수성 검증 보수화(직후 프레임), 배치 유실 제거, 어드민 fail-close, 헬스체크/롤백, 테스트 +17건 등. 보류: schema.sql 반영(개발자), jsonb 바인딩, 기존 데이터 재검증 — 상세는 11번 문서 "조치 결과", 후속 작업은 `10_BACKLOG.md` BACKLOG-012~015 (2026-06-12)

**실데이터 검증 결과 (2026-04-25, 패치 16.8):**
- 유저 풀: 1,000명 (챌린저 300 + 그마 700)
- 수집 매치: 869경기 (리메이크 6건 스킵)
- 매치 기록: 1,726건 (jungle_match_record)
- 클리어 기록: 654건 (pure_fullcamp_clear_record)
- 챔피언 통계: 161건, 상성: 814건, 클리어 통계: 330건
- 총 소요: ~62분, 에러 0건

---

## Phase 3 — 영상 녹화 및 업로드
선별된 경기를 실제 영상으로 녹화하고 YouTube에 업로드한다.

**핵심 결과물:**
- 선별된 경기의 리플레이 영상 녹화 자동화(또는 반자동화)
- YouTube 채널 운영 및 영상 업로드
- 영상 메타데이터 관리 (챔피언, 클리어 타임, 패치 버전, 소환사명 등)

**세부 진행 상황:**
- ✅ 녹화 구조 초안 및 첫 실험 절차 정리 — `12_REPLAY_RECORDING.md`, `recorder/` 폴더 준비 (2026-12-26)
- ✅ 신규 아이디어 백로그 등재 — BACKLOG-016~019 (2026-12-26)
- ⬜ 현재 패치의 녹화 후보 경기 5개 선정 (Riot API 키 재발급 필요)
- ⬜ 경기 번호로 리플레이 다운로드/재생 가능한지 윈도우에서 검증

**운영 제약:**
- 롤 클라이언트는 패치 후 이전 리플레이 재생이 불가하므로, 신기록 발견 시 **다음 패치(수요일) 전에 녹화를 완료**해야 한다.
- 초기에는 관리자가 수동으로 리플레이(.rofl) 다운로드 → 녹화 → YouTube 업로드 → `youtubeVideoId`를 DB에 등록하는 방식으로 운영한다.

---

## Phase 4 — 영상 데이터 연동 및 서빙
YouTube에 업로드된 영상 데이터를 웹사이트에 자동으로 연동하여 실서비스를 완성한다.

**핵심 결과물:**
- YouTube Data API를 통한 영상 ID 자동 수집
- DB에 영상 메타데이터 저장 (youtubeVideoId, 클리어 타임, 소환사 정보 등)
- 프론트엔드 Mock 데이터 → 실 API 데이터 전환
- 새 영상 업로드 시 웹사이트 자동 반영

---

## Backlog
각 Phase를 진행하면서 의도적으로 보류한 기능들은 `10_BACKLOG.md`에 정리한다. Backlog 항목은 특정 Phase에 종속되지 않으며, 우선순위에 따라 어느 Phase에서든 꺼내서 구현할 수 있다.
