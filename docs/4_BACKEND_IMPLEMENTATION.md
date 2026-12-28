# 4_BACKEND_IMPLEMENTATION.md (백엔드 구현 지시서)

> `9_DATA_STRATEGY.md`의 데이터 전략을 어떤 코드/모듈/배치 로직으로 실현하는지를 정의하는 문서입니다.
> `3_FRONTEND_IMPLEMENTATION.md`가 PRD의 화면을 구현하는 지시서라면, 이 문서는 데이터 전략을 구현하는 지시서입니다.

## 요약
- `9_DATA_STRATEGY.md`의 데이터 전략을 어떤 코드로 구현했는지 정리한 문서.
- 핵심은 넌블로킹(WebClient)과 블로킹(JPA)을 함께 쓰는 구조다. JPA 호출은 반드시 `Dispatchers.IO`로 격리한다.
- 파이프라인은 Step 0~5로 매일 01시(KST)에 돈다. Step 4의 저장 전에 중단되면 같은 날짜를 다시 실행해 복구할 수 있다.

## 조심할 것
- 이 문서는 2026-06 수정분을 포함한 현재 코드 기준이다. `main`에는 있지만 서버에는 아직 배포되지 않았으므로 운영 동작과 다를 수 있다 (2026-12-29 기준).
- `@Transactional` 서비스는 `suspend`로 만들지 않는다.
- **재실행으로 복구되지 않는 중단이 두 가지 있다.**
  - Step 4에서 시작 위치를 저장한 뒤 클리어 기록을 저장하기 전에 멈추면, 그 클리어 기록은 누락된다.
  - Step 5에서 멈추면 재실행해도 통계를 다시 만들지 않는다. 같은 패치의 새 경기가 들어와야 갱신된다.
- **SUCCESS가 모든 경기를 처리했다는 뜻은 아니다.** 경기별 조회가 실패해도 오류 수만 세고 계속 진행한다. 빠진 경기는 같은 날짜를 수동으로 다시 실행해야 회수된다.
- 인증 필터에서 경로를 검사할 때는 라우터와 같은 파서(`PathPattern`)를 쓴다.
- 테스트를 돌리면 `backend.env`의 실제 값이 환경 변수로 들어간다. 테스트에서 설정값을 출력하지 않는다. **`DISCORD_WEBHOOK_URL`이 있으면 통합 테스트가 실제 채널로 알림을 보낸다.**
- 로컬에서 `bootRun`을 실행하면 `backend.env`의 DB에 연결되고 01시 스케줄러도 켜진다.

## 목차
- [1. 기술 스택](#1-기술-스택)
- [2. 핵심 아키텍처: 하이브리드 I/O](#2-핵심-아키텍처-하이브리드-io)
- [3. 개발 방식: API Spec 기반 TDD](#3-개발-방식-api-spec-기반-tdd)
- [4. 패키지 구조](#4-패키지-구조)
- [5. 파이프라인 실행 흐름](#5-파이프라인-실행-흐름)

---

## 1. 기술 스택

| 항목 | 선택 | 비고 |
|------|------|------|
| 언어 | Kotlin | |
| 웹 프레임워크 | Spring WebFlux (Netty) | 넌블로킹 서버 |
| 비동기 처리 | Kotlin Coroutines (`suspend`, `Flow`) | |
| HTTP 클라이언트 | WebClient | Riot API 넌블로킹 호출 |
| ORM | Spring Data JPA (Hibernate) | 블로킹 I/O |
| DB | PostgreSQL (Supabase Free Tier) | |
| 배포 | AWS EC2 t2.micro (1 vCPU, 1GB RAM) | |

---

## 2. 핵심 아키텍처: 하이브리드 I/O

이 프로젝트는 **넌블로킹(WebClient) + 블로킹(JPA)** 을 한 서버에서 함께 사용하는 하이브리드 I/O 구조를 채택한다. t2.micro의 제한된 리소스에서 Riot API 대량 호출을 처리하기 위한 선택이다.

### 2-1. 두 개의 I/O 구역

| 구역 | 실행 환경 | 역할 | 특징 |
|------|-----------|------|------|
| **비동기/넌블로킹** | Netty EventLoop | Riot API 호출 (WebClient), 흐름 제어 | `suspend` 함수로 스레드를 점유하지 않고 대기. 호출은 1.3초 간격으로 순차 처리 (Rate Limit) |
| **동기/블로킹** | `Dispatchers.IO` | DB 저장/조회 (JPA) | 반드시 `withContext(Dispatchers.IO)`로 격리 |

### 2-2. 절대 규칙

**규칙 1: JPA 호출은 반드시 `Dispatchers.IO`로 격리한다.**

JPA는 본질적으로 블로킹 I/O이다. EventLoop 스레드에서 직접 JPA를 호출하면 서버 전체가 멈춘다.

```kotlin
// ✅ 올바른 패턴
suspend fun processMatch(matchId: String) {
    val data = webClient.get()...  // 넌블로킹 Riot API 호출

    withContext(Dispatchers.IO) {
        matchRepository.save(data)  // 블로킹 JPA → IO 스레드에서 실행
    }
}

// ❌ 금지 — EventLoop 블로킹
suspend fun processMatch(matchId: String) {
    val data = webClient.get()...
    matchRepository.save(data)  // EventLoop에서 직접 JPA 호출 → 서버 멈춤
}
```

**규칙 2: `@Transactional` 서비스는 동기 함수로 작성한다.**

코루틴의 스레드 이동(Context Switching)으로 JPA의 ThreadLocal이 유실되는 것을 방지한다.

```kotlin
// ✅ 올바른 패턴 — 트랜잭션 서비스는 일반 함수
@Service
class MatchJpaService(private val matchRepository: MatchRepository) {

    @Transactional
    fun saveMatchRecord(record: MatchRecord) {  // suspend 아님
        matchRepository.save(record)
    }
}

// 코루틴 레이어에서 호출
suspend fun handleNewRecord(record: MatchRecord) {
    withContext(Dispatchers.IO) {
        matchJpaService.saveMatchRecord(record)  // IO 스레드 안에서 동기 실행
    }
}
```

**규칙 3: 호출 방향은 항상 단방향이다.**

```
코루틴(suspend) → withContext(Dispatchers.IO) → JPA 서비스(동기)
```

JPA 서비스에서 코루틴 레이어를 역으로 호출하지 않는다.

---

## 3. 개발 방식: API Spec 기반 TDD

백엔드 API는 다음 순서로 개발한다.

```
1. API Spec 정의 (2_API_SPEC.md)
   → 엔드포인트, 요청/응답 JSON 스키마를 먼저 확정

2. 테스트 코드 작성
   → API Spec에 명시된 요청을 보내고, 명시된 응답이 오는지 검증하는 테스트
   → 이 시점에서 테스트는 실패한다 (RED)

3. API 구현
   → 테스트를 통과시키기 위한 최소한의 구현 (GREEN)

4. 리팩토링
   → 테스트가 통과하는 상태를 유지하면서 코드 정리 (REFACTOR)
```

API Spec이 곧 계약(Contract)이다. 프론트엔드는 이 스펙을 믿고 mock 데이터를 만들었고, 백엔드는 이 스펙을 만족시키는 것이 목표다.

---

## 4. 패키지 구조

```
backend/src/main/kotlin/backend/
├── BackendApplication.kt
├── config/
│   ├── AdminKeyFilter.kt             # X-Admin-Key 인증 (fail-close, /api/v1/admin/** 보호)
│   ├── OpenApiConfig.kt              # Swagger 메타 + 루트 리다이렉트 (Swagger 활성 시에만)
│   ├── RiotApiProperties.kt          # @ConfigurationProperties(prefix = "riot")
│   └── WebClientConfig.kt            # WebClient Bean 3개 (KR, ASIA, DDragon)
├── controller/
│   ├── AdminController.kt            # Riot API 키 검증/교체 (/api/v1/admin/riot-key)
│   └── PipelineController.kt         # 파이프라인 실행/상태/이력 (/api/v1/admin/pipeline/**)
├── domain/
│   ├── champion/
│   │   ├── Champion.kt               # @Entity — champion 테이블
│   │   └── ChampionRepository.kt
│   ├── match/
│   │   ├── JungleMatchRecord.kt      # @Entity — jungle_match_record 테이블
│   │   ├── JungleMatchRecordRepository.kt
│   │   ├── PureFullcampClearRecord.kt # @Entity — pure_fullcamp_clear_record 테이블
│   │   └── PureFullcampClearRecordRepository.kt
│   ├── pipeline/
│   │   ├── PipelineRunLog.kt         # @Entity — pipeline_run_log 테이블 (실행 이력)
│   │   └── PipelineRunLogRepository.kt
│   └── stats/
│       ├── ChampionStats.kt          # @Entity — @IdClass 복합 PK
│       ├── ChampionStatsRepository.kt
│       ├── ChampionMatchup.kt
│       ├── ChampionMatchupRepository.kt
│       ├── ChampionClearStats.kt
│       └── ChampionClearStatsRepository.kt
├── jpa/
│   ├── ChampionJpaService.kt         # @Transactional 동기 서비스
│   ├── JungleMatchRecordJpaService.kt
│   ├── PipelineRunLogJpaService.kt
│   ├── PureFullcampClearRecordJpaService.kt
│   └── StatsJpaService.kt
├── notification/
│   └── DiscordNotifier.kt            # Discord 웹훅 알림 (실패 시 warn 로그만)
├── pipeline/
│   ├── MatchCollectionPipeline.kt    # Step 0~5 오케스트레이션 + 중단 복구
│   ├── PipelineJobManager.kt         # 비동기 실행 + 단일 실행 보장 + 대기 큐(실행 중 포함 최대 5)
│   ├── ChampionSyncService.kt       # Step 0: DDragon → champion
│   ├── UserPoolCollector.kt          # Step 1: 챌린저+그마 puuid 수집
│   ├── MatchIdCollector.kt           # Step 2: 매치 ID 수집 + DB 중복 제거
│   ├── MatchDetailProcessor.kt      # Step 3: 매치 상세 → jungle_match_record (+ 중단 복구 조회)
│   ├── TimelineAnalyzer.kt          # Step 4: 타임라인 → 시작위치 + 순수 클리어
│   └── StatsAggregator.kt           # Step 5: 통계 집계 (변경 패치만 재집계)
├── riot/
│   ├── RiotApiClient.kt             # suspend 함수 7개, League·Match API는 429/5xx retry (DDragon 제외)
│   ├── RiotRateLimiter.kt           # Mutex + 1.3초 간격
│   └── dto/
│       ├── ChampionDataDragonDto.kt
│       ├── LeagueListDto.kt
│       ├── MatchDetailDto.kt
│       └── MatchTimelineDto.kt
└── scheduler/
    └── MatchCollectionScheduler.kt   # @Scheduled cron 매일 01시 KST → JobManager.submit
```

어드민 페이지는 `backend/src/main/resources/static/admin.html`에 있는 정적 HTML이다.

## 5. 파이프라인 실행 흐름

```
Step 0: 챔피언 동기화    — DDragon API → champion 테이블 UPSERT
Step 1: 유저 풀 수집     — League API (챌린저+그마) → puuid ~1,000명 (인메모리)
Step 2: 매치 ID 수집     — Match-V5 by puuid → 유니크 matchId Set (DB 중복 제거)
Step 3: 매치 상세 처리    — Match-V5 Detail → 정글러 2명 추출 → jungle_match_record
Step 4: 타임라인 분석     — Timeline API → 시작 위치 + 순수성 검증 → pure_fullcamp_clear_record
Step 5: 통계 집계        — DB 기반 집계 → champion_stats, champion_matchup, champion_clear_stats
```

실행 방법:
- **자동:** 매일 01시 KST (`MatchCollectionScheduler` → `PipelineJobManager.submit`)
- **수동:** `POST /api/v1/admin/pipeline/run?date=2026-04-25` (X-Admin-Key 헤더 필요. 실행 중이면 큐에 추가. 실행 중인 작업을 포함해 최대 5개)
- 유저 풀 제한(`userLimit`)은 `MatchCollectionPipeline.execute()` 파라미터로만 존재하며 API로는 노출되지 않음 (테스트용)

중단 복구:
- 파이프라인이 Step 4 전에 중단되면(배포·장애), 같은 날짜 재실행 시 `startPosition`이 비어 있는 매치를 자동으로 재분석 대상에 합류시킨다 (`MatchDetailProcessor.recoverUnanalyzedMappings`)
