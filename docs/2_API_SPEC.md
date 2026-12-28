# 2_API_SPEC.md (JungleClear.gg API 명세서)

## 요약
- 공개 API 2개(챔피언 목록, 챔피언 상세)와 어드민 API 7개의 명세.
- 공개 API는 프론트엔드 Mock 데이터의 기준이 되는 계약이다.
- 어드민 API는 구현되어 있고 `X-Admin-Key` 헤더가 필요하다.

## 조심할 것
- **공개 API 2개는 아직 구현되지 않았다.** Phase 4에서 구현한다.
- 이 문서는 2026-06 수정분을 포함한 현재 코드 기준이다. `main`에는 있지만 서버에는 아직 배포되지 않았으므로 운영 동작과 다를 수 있다 (2026-12-29 기준).
- 응답 형식이 다르다: 공개 API는 `{status, message, data}`로 감싸고, 어드민 API는 감싸지 않는다.
- `tier=MASTER`와 `region=GLOBAL`은 명세에만 있다. 현재 수집 대상은 한국 서버의 챌린저와 그랜드마스터뿐이다.
- **순위 값의 기준이 정해지지 않았다.** `tierRank`와 `popularityRank`를 어떻게 계산하는지, 인기순을 `sort`로 줄지 구현 전에 정해야 한다.
- 예시의 소환사명, 기록, 영상 ID는 실제 데이터가 아니다.

## 목차
- [💡 공통 규칙](#-공통-규칙)
- [API 1 메인 페이지: 챔피언 통합 목록 조회](#api-1-메인-페이지-챔피언-통합-목록-조회)
- [API 2 상세 페이지: 챔피언 메타데이터 및 리더보드 조회](#api-2-상세-페이지-챔피언-메타데이터-및-리더보드-조회)
- [어드민 API (Phase 2 구현 완료)](#어드민-api-phase-2-구현-완료)

---

## 💡 공통 규칙
* **Base URL:** `/api/v1`
* **Response Type:** `application/json`

## [API 1] 메인 페이지: 챔피언 통합 목록 조회

* **Endpoint:** `GET /api/v1/champions`
* **Description:** 메인 페이지의 '인기 챔피언' 섹션, 챔피언 그리드 뷰 및 검색 자동완성에 필요한 전체 챔피언 요약 통계와 완성된 이미지 URL(초상화, Splash)을 배열 형태로 반환합니다.
* **Query Parameters:**
  * `sort` (String, Optional): 정렬 기준 (`SPEED`: 클리어 빠른순(기본), `WIN_RATE`: 승률순, `NAME`: 가나다순)
  * `tier` (String, Optional): 티어 필터 (`ALL`(기본), `CHALLENGER`, `GRANDMASTER`, `MASTER`)

* **Response (Success 200 OK):**
```json
{
  "status": 200,
  "message": "챔피언 목록 조회 성공",
  "data": [
    {
      "championId": "LeeSin",
      "championNameKo": "리 신",
      "portraitUrl": "https://ddragon.leagueoflegends.com/cdn/16.6.1/img/champion/LeeSin.png",
      "splashUrl": "https://ddragon.leagueoflegends.com/cdn/img/champion/splash/LeeSin_0.jpg",
      "bestClearTime": "03:05",
      "bestClearTimeMs": 185000,
      "winRate": 51.2,
      "pickRate": 15.4,
      "tierRank": 1,
      "popularityRank": 1,
      "hasVideo": true
    },
    {
      "championId": "Nidalee",
      "championNameKo": "니달리",
      "portraitUrl": "https://ddragon.leagueoflegends.com/cdn/16.6.1/img/champion/Nidalee.png",
      "splashUrl": "https://ddragon.leagueoflegends.com/cdn/img/champion/splash/Nidalee_0.jpg",
      "bestClearTime": "02:58",
      "bestClearTimeMs": 178000,
      "winRate": 49.8,
      "pickRate": 12.1,
      "tierRank": 1,
      "popularityRank": 2,
      "hasVideo": true
    },
    {
      "championId": "Teemo",
      "championNameKo": "티모",
      "portraitUrl": "https://ddragon.leagueoflegends.com/cdn/16.6.1/img/champion/Teemo.png",
      "splashUrl": "https://ddragon.leagueoflegends.com/cdn/img/champion/splash/Teemo_0.jpg",
      "bestClearTime": null,
      "bestClearTimeMs": null,
      "winRate": 48.1,
      "pickRate": 1.2,
      "tierRank": 5,
      "popularityRank": 45,
      "hasVideo": false
    }
  ]
}
```

## [API 2] 상세 페이지: 챔피언 메타데이터 및 리더보드 조회

* **Endpoint:** `GET /api/v1/champions/{championId}`
* **Description:** 특정 챔피언의 상세 메타데이터(통계, 완성된 이미지 URL 포함)와 풀캠프 클리어 타임 TOP 10 영상 리더보드를 한 번에 반환합니다.
* **Path Variable:**
  * `championId` (String, Required): 챔피언 고유 ID (예: `LeeSin`)
* **Query Parameters:**
  * `patch` (String, Optional): 특정 패치 버전 필터링 (예: `16.6`). 값이 없으면 전체 버전 기준의 랭킹을 반환합니다.
  * `region` (String, Optional): 서버 지역 필터링 (`KR`(기본), `GLOBAL`)

* **Response (Success 200 OK):**
```json
{
  "status": 200,
  "message": "챔피언 상세 정보 조회 성공",
  "data": {
    "championMeta": {
      "championId": "LeeSin",
      "championNameKo": "리 신",
      "title": "눈먼 수도승",
      "portraitUrl": "https://ddragon.leagueoflegends.com/cdn/16.6.1/img/champion/LeeSin.png",
      "splashUrl": "https://ddragon.leagueoflegends.com/cdn/img/champion/splash/LeeSin_0.jpg",
      "tierRank": 1,
      "winRate": 51.2,
      "pickRate": 15.4,
      "banRate": 8.2,
      "bestClearTime": "03:05",
      "bestClearTimeMs": 185000,
      "bestClearPatch": "16.6"
    },
    "videos": [
      {
        "rank": 1,
        "clearTime": "03:05",
        "clearTimeMs": 185000,
        "patchVersion": "16.6",
        "summonerName": "Hide on bush",
        "summonerTier": "CHALLENGER",
        "youtubeVideoId": "dQw4w9WgXcQ"
      },
      {
        "rank": 2,
        "clearTime": "03:08",
        "clearTimeMs": 188000,
        "patchVersion": "16.5",
        "summonerName": "Canyon",
        "summonerTier": "CHALLENGER",
        "youtubeVideoId": "aB1cD2eF3gH"
      },
      {
        "rank": 3,
        "clearTime": "03:10",
        "clearTimeMs": 190000,
        "patchVersion": "16.6",
        "summonerName": "Peanut",
        "summonerTier": "GRANDMASTER",
        "youtubeVideoId": "jK3lM4nO5pQ"
      }
    ]
  }
}
```

---

## 어드민 API (Phase 2 구현 완료)

모든 어드민 API는 `X-Admin-Key` 헤더 인증이 필요하다 (`AdminKeyFilter`, fail-close — 키 미설정 시 전체 403).
위의 공개 API와 달리 `{status, message, data}` 래퍼 없이 **bare DTO**를 반환한다. 상세 스키마는 Swagger(로컬, `SWAGGER_ENABLED=true`) 또는 컨트롤러 코드를 참조할 것.

| 메서드 | 경로 | 설명 |
|--------|------|------|
| POST | `/api/v1/admin/pipeline/run?date=` | 파이프라인 비동기 실행 (실행 중이면 큐 추가, 실행 중인 작업을 포함해 5개면 429, 동일 일자 중복 409) |
| GET | `/api/v1/admin/pipeline/job/current` | 현재 실행 중인 Job 상태 (없으면 빈 응답) |
| GET | `/api/v1/admin/pipeline/job/queue` | 대기 큐 목록 |
| GET | `/api/v1/admin/pipeline/status?date=` | 특정 일자 완료 여부 (한 번이라도 SUCCESS면 completed=true) |
| GET | `/api/v1/admin/pipeline/runs?limit=` | 실행 이력 (최신순, 기본 20) |
| GET | `/api/v1/admin/riot-key/validate` | Riot API 키 유효성 검증. 키가 무효여도 200이며 `valid: false`로 구분 |
| POST | `/api/v1/admin/riot-key` | Riot API 키 교체. 요청 본문 `{"apiKey": "..."}`. 검증 후 교체하고, 실패하면 기존 키를 유지한다. 실패해도 200이며 `success: false`로 구분 |

> **참고:** 공개 API(챔피언 목록/상세)는 Phase 4에서 구현 예정이며, 구현 시 위 응답 래퍼 규약(`{status, message, data}`)을 따른다.
