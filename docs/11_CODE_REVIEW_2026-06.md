# 11_CODE_REVIEW_2026-06.md (전면 코드 재검토 보고서)

> 작성일: 2026-06-12 | 범위: 백엔드 + 프론트엔드 + 인프라/CI/CD + SQL + 문서 전체
> 모든 P0/P1 항목은 원본 코드에서 직접 재검증함. 코드 수정은 하지 않음 (합의 후 별도 진행).

## 요약
- 2026-06-12에 전체 코드를 검토한 결과와 조치 기록이다. P0 1건, P1 7건, P2 14건과 P3 다수를 찾았다.
- 대부분 같은 날 수정했고, 남은 항목은 BACKLOG-012 ~ 015로 옮겼다.

## 조심할 것
- **검토 당시의 기록이다.** 본문의 줄 번호와 문제 설명은 수정 전 코드 기준이다. 결과는 "조치 결과"를 본다.
- "조치 결과"와 "운영 반영 시 주의"의 틀린 내용은 2026-12-27에 바로잡았다 (P1-2, 테스트 수, 재검증 방법, 첫 배포 안내).
- P1-3의 어드민 인증은 2026-12-26에 추가로 보강했다.
- 여기 적힌 수정은 `main`에 있지만 아직 서버에 배포되지 않았다 (2026-12-29 기준). 배포 전에 "운영 반영 시 주의"를 읽는다.

## 목차
- [베이스라인 (검토 시점 스냅샷)](#베이스라인-검토-시점-스냅샷)
- [발견 건수](#발견-건수)
- [P0 — 즉시 위험](#p0--즉시-위험)
- [P1 — 수정 필요](#p1--수정-필요)
- [P2 — 개선 권장](#p2--개선-권장)
- [P3 — 참고 (요약)](#p3--참고-요약)
- [부록 A: 추가 권장 테스트 목록](#부록-a-추가-권장-테스트-목록)
- [부록 B: 수정 우선순위 제안 (합의용)](#부록-b-수정-우선순위-제안-합의용)
- [조치 결과 (2026-06-12 수정 완료)](#조치-결과-2026-06-12-수정-완료)

---

## 베이스라인 (검토 시점 스냅샷)

- 백엔드 `./gradlew test`: **전체 통과** (BUILD SUCCESSFUL)
- 프론트 `npm run lint`: 경고 2건 (layout.tsx 커스텀 폰트), 에러 0건
- 프론트 `npx tsc --noEmit`: 에러 1건 — `.next/types`가 삭제된 `test-tierup` 라우트 참조 (스테일 아티팩트, 소스 문제 아님)

## 발견 건수

| 우선순위 | 건수 | 한 줄 요약 |
|---|---|---|
| **P0** | 1 | 배포가 실행 중 파이프라인을 죽이면 그날 클리어 기록이 **영구 누락**되는 구조 (게이트 없음 + 복구 불가) |
| **P1** | 7 | 순수성 검증 누수, 배치 저장 silent 유실, 어드민 인증 fail-open, 이벤트 루프 블로킹, schema.sql 드리프트, 헬스체크/롤백 부재, 핵심 컴포넌트 테스트 공백 |
| **P2** | 14 | 동시성 가시성, Swagger 기본 공개, CI 인젝션, 메모리 성장, 프론트 검색/크래시 예고 등 |
| **P3** | 다수 | 코드 위생, 문서 stale, 접근성 |

1차 탐색에서 나왔던 일부 주장은 검증 결과 **사실이 아님**을 확인하고 제외함:
env 키 "저장소 노출"(gitignore됨, 커밋 이력 없음), JobManager "메모리 누적 OOM"(완료 시 참조 해제), RateLimiter "간격 계산 오류"(요청 시작 간격 보장으로 올바름), saveAll "순서 비보장"(SimpleJpaRepository는 입력 순서 유지), ChampionGrid "필터 중복"(유일한 필터 지점이라 제거하면 안 됨).

---

## P0 — 즉시 위험

### P0-1. 배포 ↔ 파이프라인 충돌 시 데이터 영구 누락 (복합)

**구성 요소 1 — 배포 게이트 부재**: `.github/workflows/deploy-backend.yml:46-55`는 `backend/**` push 시 무조건 `systemctl stop`을 실행한다. CLAUDE.md의 "파이프라인 실행 중 배포 금지" 규칙이 수동 확인에만 의존하며, 이미 존재하는 `GET /api/v1/admin/pipeline/job/current`로 자동 게이트를 만들 수 있는데도 없다.

**구성 요소 2 — 중단 시 복구 불가**: 파이프라인이 Step 3(매치 저장) 이후 Step 4(타임라인 분석) 전에 죽으면, 같은 날짜를 재실행해도 Step 2의 중복 제거(`MatchIdCollector.kt:48-55`, `allMatchIds - existingMatchIds`)가 이미 저장된 매치를 제외한다. `startPosition IS NULL`인 레코드를 재분석하는 복구 경로가 코드에 없으므로 **해당 매치들의 클리어 기록(서비스의 핵심 산출물)은 영구 누락**된다.

**권장**: ① deploy job의 stop 직전에 `job/current` 폴링 게이트 추가 (실행 중이면 대기 또는 실패). ② 파이프라인에 복구 경로 추가 — 예: Step 4 시작 시 `startPosition IS NULL`인 당일 레코드를 분석 대상에 합류.

---

## P1 — 수정 필요

### P1-1. 순수성 검증이 문서의 보수성 원칙을 위반 (오염 데이터 통과)
`TimelineAnalyzer.kt:166-173` — 미니언 킬/챔피언 딜 검사를 **4레벨 직전 프레임** 스냅샷으로 수행. 스냅샷은 60초 간격이므로 직전 프레임~4레벨 사이 최대 60초간의 미니언 흡수·교전이 잡히지 않는다. `9_DATA_STRATEGY.md:311`의 원칙은 "놓치는 데이터는 있어도 **오염된 데이터가 통과해서는 안 된다**"인데, 이 구현은 정반대 방향(오염 통과)으로 새는 구조다. 문서 자신도 319행에서 "보수적 방향이므로 허용"이라 쓰고 있어 **문서 내부 모순**.
**부속 (P2)**: `TimelineAnalyzer.kt:156`의 `event.timestamp >= level4Timestamp` break는 4레벨 달성과 **동일 타임스탬프**의 킬 이벤트를 검사에서 제외한다. 킬 경험치로 4레벨을 찍은 경우(흔한 갱 킬 시나리오)가 순수 기록으로 통과하고, 킬 XP 덕에 상위 기록으로 랭크될 가능성이 높다.
**권장**: 검사 프레임을 4레벨 **직후** 첫 프레임(누적 스냅샷)으로 변경(오탐 방향 허용은 문서가 이미 승인), 이벤트 검사를 `<=`(동시 포함)로 변경, 문서 동기화. 기존 적재 데이터의 재검증 여부도 결정 필요.

### P1-2. 배치 저장 실패 시 최대 50경기 silent 유실
`MatchDetailProcessor.kt:163-185` — `saveBatchAndCollectMappings`가 예외를 삼키고 0을 반환하면 호출부(72-76행)가 `batch.clear()`를 실행한다. DB 일시 장애 한 번에 최대 50경기가 저장도, `junglersByMatch` 매핑도(→ Step 4 분석도) 없이 사라지며 `errors` 카운트에도 잡히지 않아 **파이프라인은 성공으로 보고**된다.
**권장**: 예외를 전파해 파이프라인 FAILED 처리하거나, 최소한 재시도 + errors 집계.

### P1-3. 어드민 인증 fail-open
`AdminKeyFilter.kt:26` — `adminApiKey.isBlank()`면 보호 경로 전체를 무인증 통과. `application.yaml:23`의 기본값이 빈 문자열(`${ADMIN_API_KEY:}`)이고 `deploy/ec2-setup.sh:28-33`의 env 템플릿에 `ADMIN_API_KEY`가 아예 없어, **셋업 절차대로 하면 공인 도메인(api.clearjungle.win)에서 파이프라인 실행·Riot 키 교체 API가 열린 상태**가 된다. (현재 운영 env에 키가 설정돼 있는지는 리포에서 확인 불가 — 어드민 페이지를 키로 쓰고 있으므로 설정돼 있을 가능성이 높지만, 설계 자체가 fail-open.)
**권장**: 키 미설정 시 보호 경로 403(fail-close) + env 템플릿에 변수 추가. 키 비교의 타이밍 공격(P3)은 `MessageDigest.isEqual` 정도로 함께 정리 가능.

### P1-4. 이벤트 루프에서 블로킹 JPA 호출 (자체 규칙 1 위반)
`PipelineController.kt:66,85` — suspend 핸들러(`status()`, `runs()`)가 `withContext(Dispatchers.IO)` 없이 `@Transactional` JPA를 직접 호출. `4_BACKEND_IMPLEMENTATION.md` 규칙 1("JPA는 반드시 Dispatchers.IO 격리, EventLoop 직접 호출 시 서버 멈춤")의 명백한 위반. t2.micro(1 vCPU)는 Netty 이벤트 루프가 1~2개뿐이라 DB가 느려지는 순간 **API 전체가 멈춘다**. 그 외 pipeline 패키지 전체는 규칙을 준수함(전수 확인 완료).
**부속 (P2)**: `AdminController.kt:50-55`의 `File.readText/writeText`도 동일 계열(블로킹 파일 I/O 미격리).
**권장**: 두 핸들러에 `withContext(Dispatchers.IO)` 래핑.

### P1-5. schema.sql에 pipeline_run_log 누락 (스키마 SSOT 드리프트)
`backend/sql/schema.sql`은 6개 테이블만 정의 — `PipelineRunLog` 엔티티와 테스트 스키마(`src/test/resources/schema.sql`)에는 존재하는 `pipeline_run_log`가 없다. 운영 DB에는 수동 생성된 것으로 보이며, 재구축/복구 시 schema.sql만으로 환경 재현이 불가능하다.
**권장**: 개발자가 직접 schema.sql에 반영 (DDL은 CLAUDE.md 규칙상 개발자 수행). `target_date` 인덱스 포함 권장.

### P1-6. 배포 헬스체크 무의미 + 롤백 수단 부재
`deploy-backend.yml:54-55` — systemd `Type=simple`(ec2-setup.sh)이라 `sleep 10; systemctl is-active`는 Spring 부팅 실패와 무관하게 통과한다(`Restart=always` 크래시 루프 중에도 active로 보임). 이전 JAR 백업 없이 덮어쓰고(51-52행) 아티팩트 보존 1일이라, 부팅 불가 JAR 배포 시 복구 수단이 없다.
**권장**: actuator health 또는 실제 엔드포인트 curl 폴링 + `app.jar.prev` 백업/복원 스텝.

### P1-7. 운영 핵심 컴포넌트 테스트 공백
테스트 0건: `PipelineJobManager`(큐/동시성), `PipelineController`, `AdminController`, `AdminKeyFilter`(보안), `MatchCollectionPipeline` 실패 경로, `MatchCollectionScheduler`. 기존 테스트도 핵심 분기 누락: 429 재시도 소진, `saveAll` 실패 유실(P1-2), 4레벨 미달 경기, `pipeline_run_log` 기록 검증 등. 상세 시나리오 목록은 부록 A.

---

## P2 — 개선 권장

| # | 위치 | 내용 |
|---|---|---|
| P2-1 | `PipelineJobManager.kt:110-121, 29-43` | `PipelineJob` 필드가 `@Volatile` 없는 `var`(파이프라인 스레드가 쓰고 HTTP 스레드가 읽음 — 가시성), `submit()`의 큐 크기·중복 날짜 체크가 check-then-act(동시 submit 시 한도 초과/중복 가능). 호출자가 어드민+스케줄러뿐이라 실위험은 낮음 |
| P2-2 | `application.yaml:29-34` | Swagger 기본값 `true` + `use-root-path` — env 누락 시 프로덕션 루트에 어드민 API 스펙 공개. 기본값 `false`로 반전 권장 |
| P2-3 | `deploy-backend.yml:39` | 커밋 메시지가 셸 문자열에 직접 보간 — `$( )` 포함 커밋 메시지로 self-hosted 러너(sudo 가능)에서 명령 실행 가능. `env:` 블록 + `jq --arg`로 전달 |
| P2-4 | `deploy-backend.yml:10-33` | `concurrency` 그룹 없음(연속 push 시 구버전이 나중에 배포될 수 있음) + 테스트 없이 `bootJar`만 실행 후 배포 |
| P2-5 | `StatsAggregator.kt:29-46` | 매 실행마다 **전체 패치**의 전체 레코드 + 전체 클리어 기록을 메모리 로드해 재집계. 데이터가 수만 행으로 늘면 -Xmx512m에서 OOM 1순위. 당일 영향 패치만 집계하거나 SQL GROUP BY로 전환 |
| P2-6 | `WebClientConfig.kt:23-30` | `krWebClient`에 5MB 버퍼 미적용(기본 256KB) — 그마 리그 응답(~700명)이 한계에 근접할 수 있음 [실측 미확인]. asia처럼 `largeBufferStrategies` 적용 권장 |
| P2-7 | `JungleMatchRecord.kt` 등 jsonb 컬럼 | `columnDefinition = "jsonb"` + String 바인딩에 `@JdbcTypeCode(SqlTypes.JSON)` 부재 — 동작이 `DB_URL`의 `stringtype` 파라미터에 숨어 의존할 가능성 [미확인]. 어노테이션 명시로 의존 제거 |
| P2-8 | `AdminController.kt:45-67` | 키 교체 시 검증 없이 즉시 교체(잘못된 키면 구 키 유실), 개행 포함 입력이 env 파일에 그대로 주입됨(`RIOT_API_KEY=x\nFOO=y`), `RIOT_API_KEY=` 라인이 없어도 `fileUpdated=true` 반환 |
| P2-9 | `ec2-setup.sh:52` + 1GB RAM | JVM(-Xmx512m+Metaspace+Netty 다이렉트 버퍼) + cloudflared + Actions 러너 합산 시 OOM killer 위험, 스왑 미설정. 스왑 1-2GB + `MaxMetaspaceSize`/`MaxDirectMemorySize` 상한 명시 |
| P2-10 | `application.yaml:4-8` | Hikari 전부 기본값(풀 10) — Supabase free tier 연결 상한 공유 환경에서 과점유. `maximum-pool-size: 3~5`, `keepalive-time` 명시 권장 |
| P2-11 | `frontend/src/data/mock.ts:9` + `SearchBar.tsx:18-21` | "리 신"(공백) vs 스펙 "리신" + 단순 `includes()` 매칭 → 유저가 "리신" 입력 시 검색 0건. 공백 제거 정규화 + 백엔드와 표기 합의 |
| P2-12 | `SearchBar.tsx:60` + `SearchDropdown.tsx:12-21` | "검색 결과가 없습니다" UI가 도달 불가(결과 있을 때만 드롭다운 렌더). 조건을 `query.trim().length > 0`으로 |
| P2-13 | `champions/[id]/page.tsx:25` + `VideoPlayer.tsx:16` | 백엔드 연동 시 `videos: []` 응답이면 `video.youtubeVideoId`에서 TypeError. 빈 배열 가드 필요 (현재 mock에서는 도달 불가 — 연동 전 필수 준비 항목) |
| P2-14 | `docs/2_API_SPEC.md` | 실제 구현된 어드민 7개 엔드포인트가 명세에 전무 + 응답 envelope(`{status,message,data}`) 계약이 실제 컨트롤러(bare DTO)와 불일치 — Phase 4 연동 시 충돌 예정 |

## P3 — 참고 (요약)

- **백엔드**: `MatchCollectionPipeline.kt:54-73` Step 0·runLog 생성이 try 밖이라 Step 0 실패 시 FAILED 기록이 안 남음 / `callWithRetry` 4번째 시도는 429 무방비, 5xx 재시도 없음 / `RiotApiProperties.apiKey` 런타임 교체 시 `@Volatile` 부재 / `WebClientConfig.riotTokenFilter()` 데드 코드 / `/status`는 최신 실행만 보므로 성공 후 재실행 실패 시 `completed=false` / `start_position`에 문서에 없는 `"UNKNOWN"` 값 저장됨(클리어 통계 그룹으로 집계될 수 있음) / Discord 알림이 스텝마다 동기 await(지연 결합, 미미함)
- **프론트**: `notFound()` 뒤 `useState`(hooks 관례 위반, 런타임 무해) / `"use client"` 페이지라 `generateMetadata` 불가(챔피언별 OG 메타 없음) / 키보드 내비게이션·aria-label·`aria-hidden` 부재 / GNB 두 메뉴가 모두 `href="/"` / Google Fonts `<link>` 직접 로드(lint 경고 2건) / `ChoGath` vs `Chogath` ID 표기 불일치 / `.next` 스테일 타입 에러
- **인프라/문서**: 워크플로우 트리거 paths에 자기 자신 미포함 / Gradle 캐시 미사용 / 로깅·journald 상한 미설정 / `5_DEPLOYMENT_ARCHITECTURE.md` "Ubuntu 26.04"(존재하지 않는 버전) / `4_BACKEND_IMPLEMENTATION.md` 실행 경로·패키지 구조 stale(`/api/v1/pipeline/run`→실제는 `/api/v1/admin/pipeline/run`, `limit` 파라미터 미노출, 신규 컴포넌트 7종 누락) / `9_DATA_STRATEGY.md` ERD에 `start_count`/`total_games` 누락 / `8_LOL_DOMAIN_KNOWLEDGE.md` "돌거인"/"돌거북" 중복 의심 / OpenApiConfig 루트 리다이렉트가 Swagger 비활성 시에도 동작(`/`→죽은 페이지)

**검증 일치 확인(이상 없음)**: 캠프 좌표 12쌍, 레벨 4 기준, 리메이크 300초, 1분 시점 프레임, queue=420, 밴 중복 제거, 패치 파싱 — 문서·코드 전수 일치. 프론트 타입은 API 스펙과 필드 단위 일치, DESIGN_SYSTEM.md 준수 양호.

---

## 부록 A: 추가 권장 테스트 목록

| 우선순위 | 대상 | 시나리오 |
|---|---|---|
| P1 | PipelineJobManager | 큐 가득참→QueueFullException, 동일 날짜 중복(실행 중/큐), 완료 후 processNext 연쇄, 실패 job→FAILED 후 다음 진행, 동시 submit TOCTOU |
| P1 | PipelineController | WebTestClient: run 응답 스키마, 큐 풀→429, 중복→409, 잘못된 date→400 |
| P1 | AdminKeyFilter | 키 미설정 동작(fail-close 변경 후), 키 불일치→403, 일치→통과, 비보호 경로 |
| P1 | RiotApiClient | 4연속 429→최종 예외, Retry-After 부재 기본 10초 |
| P1 | MatchCollectionPipeline | Step 중 예외→runLog FAILED+errorMessage 저장 |
| P2 | MatchDetailProcessor | saveAll 실패 처리(P1-2 수정 후), 배치 경계(50건), normalizer 분기, 에러 후 계속 진행 |
| P2 | TimelineAnalyzer.analyze | metadata fallback, 4레벨 미달, 에러 카운트, UNKNOWN 저장 경로 |
| P2 | 통합 테스트 보강 | pipeline_run_log SUCCESS 검증, 매치 0건 날짜, JobManager 경유 실행 |
| P3 | DiscordNotifier, StatsAggregator, Scheduler | blank URL 스킵, 밴 JSON 파싱 실패, submit 예외 삼킴 |

## 부록 B: 수정 우선순위 제안 (합의용)

1. **1차 (데이터 정합성·보안)**: P0-1(배포 게이트+복구 경로), P1-1(순수성 검증), P1-2(배치 유실), P1-3(fail-open), P1-4(Dispatchers.IO)
2. **2차 (운영 안정성)**: P1-5(schema.sql — 개발자 직접), P1-6(헬스체크/롤백), P2-2(Swagger), P2-3/4(CI), P2-9/10(메모리/풀)
3. **3차 (성장 대비·연동 준비)**: P2-5(집계 증분화), P1-7+부록A(테스트), P2-11~14(프론트 연동 준비), 문서 동기화

---

## 조치 결과 (2026-06-12 수정 완료)

전 항목 일괄 수정을 진행함. 백엔드 테스트 전체 통과(통합 테스트 포함, 신규 테스트 +23건), 프론트 lint/tsc 통과 상태.

### 수정 완료
- **P0-1**: ① deploy 워크플로우에 파이프라인 게이트 추가 — 배포 전 `job/current`를 폴링해 실행 중이면 최대 60분 대기 후 중단. ② 복구 경로 추가 — Step 4 시작 시 `startPosition IS NULL`인 동일 일자 매치를 재분석 대상에 자동 합류 (`MatchDetailProcessor.recoverUnanalyzedMappings`)
- **P1-1**: 순수성 검증을 4레벨 **직후** 프레임(누적 스냅샷) 기준으로 변경 + 동일 timestamp 킬 포함(`<=` 경계). 회귀 테스트 3건 추가, DS-4 문서 동기화. 통합 테스트 픽스처도 누적 스냅샷 형태로 교정
- **P1-2**: 배치 저장 실패를 삼키지 않도록 변경 (silent 유실 제거). 중간 배치가 실패하면 오류로 세고 배치를 유지해 다음 경기 때 다시 저장한다. 마지막 배치가 실패하면 FAILED로 끝나며, 저장되지 않은 경기는 같은 날짜를 재실행하면 다시 수집된다
- **P1-3**: AdminKeyFilter fail-close 전환 + `MessageDigest.isEqual` 상수 시간 비교 + ec2-setup.sh env 템플릿에 `ADMIN_API_KEY` 추가. 테스트 6건 신규
- **P1-4**: PipelineController `status`/`runs`에 `Dispatchers.IO` 격리, AdminController 파일 I/O도 격리
- **P1-6**: 헬스체크를 실제 HTTP 응답(200/403) 폴링으로 교체(최대 150초) + `app.jar.prev` 백업/자동 롤백 + 아티팩트 보존 7일
- **P1-7**: PipelineJobManagerTest(5), AdminKeyFilterTest(6), RiotApiClient 재시도 소진/5xx/404(3), MatchDetailProcessor 복구·전파(4), StatsAggregator 신규 동작(2) 추가
- **P2-1**: `PipelineJob` 가변 필드 `@Volatile` + `submit`/완료 처리 `synchronized` (TOCTOU 제거), 코루틴 스코프 `SupervisorJob` 추가
- **P2-2**: Swagger 기본값 `false` + 루트 리다이렉트를 Swagger 활성 시에만 등록
- **P2-3/4**: 커밋 메시지 env 전달 + python3 JSON 직렬화(인젝션 제거), `concurrency` 그룹, 빌드 전 `./gradlew check`, Gradle 캐시, workflow 자기 자신 paths 포함
- **P2-5**: 통계 집계를 이번 실행에서 변경된 패치로 한정(`aggregate(targetPatches)`), 클리어 기록도 해당 패치 매치에 연결된 것만 청크 조회
- **P2-6**: krWebClient에도 5MB 버퍼 적용 (+ 미사용 `riotTokenFilter` 데드 코드 제거)
- **P2-8**: 키 형식 검증(영숫자·하이픈) + 검증 후 교체(실패 시 롤백) + env 파일 라인 존재 확인 후 갱신
- **P2-9**: ec2-setup.sh에 스왑 2GB, `MaxMetaspaceSize`/`MaxDirectMemorySize` 상한, journald 500M 상한 추가
- **P2-10**: Hikari `maximum-pool-size: 5` 등 명시
- **P2-11~13**: 공백 무시 검색 정규화, 빈 결과 드롭다운 표시, `videos: []` 가드("영상 준비중"), ESC 닫기, aria-label/aria-hidden, Chogath 표기 통일, hooks 순서 교정, stale `.next` 제거
- **P2-14**: 2_API_SPEC에 어드민 API 섹션 추가 (bare DTO 규약 명시)
- **P3 일괄**: Step 0 실패 시 FAILED runLog 기록, 429 마지막 시도 보호 + 5xx 재시도, `RiotApiProperties.apiKey` `@Volatile`, `/status` any-SUCCESS 의미 보정, UNKNOWN 클리어 통계 제외 + 문서화, 0_MASTER_GUIDE env 표 갱신, 4_BACKEND_IMPLEMENTATION 경로·패키지 구조 동기화, 9_DATA_STRATEGY ERD 보강

### 보류 (개발자 결정 필요)
- **P1-5 (schema.sql `pipeline_run_log` 누락)**: CLAUDE.md 규칙상 SQL 파일은 개발자 직접 수정. `src/test/resources/schema.sql:73`의 테스트 스키마를 참고해 반영 권장 (`target_date` 인덱스 포함)
- **P2-7 (jsonb `@JdbcTypeCode`)**: 테스트 H2 스키마가 json 컬럼을 TEXT로 정의하고 있어 어노테이션 추가 시 테스트 호환성이 깨질 수 있음. 운영 `DB_URL`의 `stringtype` 파라미터 확인 후 테스트 스키마와 함께 전환 필요
- **기존 적재 데이터 재검증**: 순수성 기준 강화(P1-1) 이전에 적재된 `pure_fullcamp_clear_record`에는 느슨한 기준 통과분이 포함될 수 있음. 재검증 또는 유지 여부 결정 필요. 과거 일자를 재실행해도 이미 분석한 경기는 건너뛰므로 재검증되지 않는다 (BACKLOG-013)
- **P3 잔여**: next/font 전환(시각 회귀 위험), GNB Leaderboards 링크(제품 결정), `5_DEPLOYMENT_ARCHITECTURE.md` Ubuntu 버전 표기(실제 EC2 OS 확인 필요), 8_LOL_DOMAIN_KNOWLEDGE 돌거인/돌거북 중복 의심(도메인 사실 확인 필요)

### 운영 반영 시 주의
1. **EC2 backend.env에 `ADMIN_API_KEY`가 반드시 설정되어 있어야 함** — fail-close 전환으로 미설정 시 어드민 페이지·배포 게이트가 모두 403으로 막힘
2. Swagger 기본값이 `false`로 바뀌어 로컬에서 쓰려면 `SWAGGER_ENABLED=true` 필요
3. systemd 유닛(JVM 플래그)·스왑은 ec2-setup.sh 재실행 또는 수동 반영 필요
4. 파이프라인 게이트는 push한 커밋의 워크플로우로 실행되므로 **첫 배포부터 동작한다.** 그래도 60분 제한이 있으므로 어드민 페이지에서 유휴 상태를 확인하고 push할 것
