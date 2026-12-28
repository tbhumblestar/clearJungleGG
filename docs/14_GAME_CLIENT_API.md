# 14_GAME_CLIENT_API.md (롤 클라이언트와 게임 프로그램의 로컬 API)

> 윈도우 PC에 설치된 롤 프로그램이 PC 안에서만 여는 API를 정리한다. 인터넷으로 호출하는 Riot API는 `6_RIOT_API_GUIDE.md`를 본다.
> 알게 된 것은 이 문서에 계속 추가한다. 녹화 프로그램의 설계와 실험 기록은 `12_REPLAY_RECORDING.md`에 쓴다.

## 요약
- 로컬 API는 두 개다. **LCU**(롤 클라이언트)로 리플레이를 받아 게임을 켜고, **게임 프로그램 API**(2999 포트)로 시간, 카메라, 녹화를 조작한다.
- 리플레이에서 선수 한 명의 지도 좌표를 카메라 좌표로 계산할 수 있다. 10명을 한꺼번에 얻는 방법은 화면 위치까지만 확인했다.
- 게임 프로그램에 녹화 기능이 있어 OBS 없이 webm 영상을 만들 수 있다.
- 체력, 스킬, 버프는 리플레이에서 API로 얻을 수 없다.

## 조심할 것
- 확인한 내용은 2026-12-28~29, 패치 16.24, 리플레이 3경기 기준이다. 패치로 바뀔 수 있다.
- **"미확인"으로 표시한 내용은 사실로 인용하지 않는다.**
- LCU는 Riot이 공식 지원하지 않는 것으로 알려져 있다. **Riot의 사용 정책은 아직 확인하지 않았다.**
- 진행 중인 게임에는 쓰지 않는다. 리플레이에만 쓴다.
- `lockfile`의 비밀번호는 출력하거나 커밋하지 않는다.
- API가 "카메라 고정됨"이라고 답해도 실제로는 움직이지 않을 수 있다. 카메라 좌표가 바뀌는지 확인한다.
- `creepScore`(CS)는 10 단위로만 바뀌는 것으로 보인다. 캠프 처치 시각을 구하는 데 그대로 쓸 수 없다.

## 목차
- [1. 전체 구조](#1-전체-구조)
- [2. LCU (롤 클라이언트)](#2-lcu-롤-클라이언트)
- [3. 게임 프로그램 API (2999 포트)](#3-게임-프로그램-api-2999-포트)
- [4. 카메라 고정](#4-카메라-고정)
- [5. 녹화](#5-녹화)
- [6. 선수 위치 얻기](#6-선수-위치-얻기)
- [7. 경기 정보](#7-경기-정보)
- [8. 미확인 목록](#8-미확인-목록)

---

## 1. 전체 구조

```
LCU (롤 클라이언트)                   게임 프로그램 (2999 포트)
다운로드 → 상태 확인 → 재생 시작  →  시간 이동 → 카메라 고정 → 녹화
```

| | LCU | 게임 프로그램 API |
|---|---|---|
| 프로그램 | `LeagueClient.exe` | `League of Legends.exe` |
| 주소 | `https://127.0.0.1:{포트}` (켤 때마다 바뀜) | `https://127.0.0.1:2999` |
| 인증 | Basic 인증 (`lockfile`) | 없음 |
| 켜지는 때 | 클라이언트 실행 중 | 게임 또는 리플레이 실행 중 |
| 준비 | 로그인 | `/replay/...`는 `game.cfg` 설정 필요 |

둘 다 자체 서명 인증서를 쓴다. 인증서 검증은 `127.0.0.1`에 대해서만 끈다.

**LCU란:** 롤 클라이언트가 PC 안에 열어 두는 API다. 클라이언트 화면의 버튼이 하는 일을 HTTP 요청으로 대신 시킬 수 있다. Riot 서버와의 통신은 로그인된 클라이언트가 한다.

**리플레이란:** `.rofl` 파일은 동영상이 아니라 경기 기록이다. 평소 게임할 때 쓰는 게임 프로그램이 이 기록을 읽어 경기를 다시 그린다. (파일 내부는 열어 보지 않았고, 일반적으로 알려진 내용이다)
* 매번 새로 그리므로 카메라를 아무 선수에게나 붙일 수 있다.
* 같은 버전의 게임이 필요하므로 패치가 바뀌면 재생할 수 없다.
* 파일을 직접 해독하지 않고, 재생 중인 게임에 API로 물어본다.

## 2. LCU (롤 클라이언트)

**접속:** 롤 설치 폴더의 `lockfile`은 `이름:PID:포트:비밀번호:프로토콜` 형식이다. 사용자명 `riot`과 이 비밀번호로 Basic 인증을 한다. 클라이언트가 파일을 열어 두고 있으므로 공유 읽기로 연다.

**확인한 API**

| API | 용도 |
|---|---|
| `GET /lol-replays/v1/configuration` | 로그인 여부, 게임 버전, 재생 중인지 확인 |
| `GET /lol-gameflow/v1/gameflow-phase` | 로비, 챔피언 선택, 게임 중 등 현재 단계. 리플레이 재생 중에는 `None`이었다 |
| `POST /lol-replays/v1/rofls/{gameId}/download` | 리플레이 다운로드 |
| `GET /lol-replays/v1/metadata/{gameId}` | 다운로드 상태 조회 |
| `POST /lol-replays/v1/rofls/{gameId}/watch` | 재생 (게임 프로그램 실행) |
| `GET /lol-match-history/v1/games/{gameId}` | 경기 정보 (참가자, 큐, 버전) |
| `GET /lol-match-history/v1/products/lol/current-summoner/matches` | 로그인한 계정의 최근 경기 |

* `gameId`는 `match_id`의 숫자 부분이다. (예: `KR_8151787115` → `8151787115`)
* `download`와 `watch`의 요청 본문은 `{"componentType": "replay-button_match-history"}`를 썼다.
* 클라이언트가 모르는 경기는 `metadata`가 404다. 이때도 `download`는 메타데이터를 먼저 만들지 않고 바로 됐다. (본인이 참가한 경기 1건에서 확인. 참가하지 않은 경기는 8절 참고)
* 상태값: `download`는 받을 수 있음, `watch`는 받아서 재생할 수 있음.
* 파일은 `내 문서\League of Legends\Replays\KR-{gameId}.rofl`에 저장된다. 확인한 크기는 14분 경기 약 7MB, 40분 경기 약 24MB다.

## 3. 게임 프로그램 API (2999 포트)

**준비:** 롤 설치 폴더의 `Config\game.cfg`에서 `[General]`에 `EnableReplayApi=1`을 넣고 게임을 켠다. 재생을 시작한 뒤 몇 초 동안은 404가 나오므로 응답이 올 때까지 다시 시도한다.

**전체 목록:** 게임이 켜져 있을 때 `GET /swagger/v3/openapi.json`으로 받는다. 패치가 바뀌면 다시 받아 비교한다. 비교할 16.24 원본은 윈도우 PC의 `내 문서\JungleClear\game-client-openapi-16.24.json`에 있다.

| API | 용도 |
|---|---|
| `GET` `POST /replay/playback` | 시간(`time`, 초), 배속(`speed`), 일시정지(`paused`), 이동 중 여부(`seeking`), 전체 길이(`length`) |
| `GET` `POST /replay/render` | 카메라, 화면 요소, 안개 |
| `GET` `POST /replay/recording` | 녹화 |
| `GET` `POST /replay/sequence` | 시간별 카메라 움직임 (`POST` 미확인) |
| `GET` `POST /replay/particles` | 이펙트 표시 (미확인) |
| `GET /replay/game` | 게임 프로세스 번호 |
| `GET /liveclientdata/...` | 경기 정보. 7절 참고 |
| `GET` `PUT /replay/banners` | e스포츠 배너 (폐기 예정) |
| `/Help`, `/Subscribe`, `/async/...` 등 | 내부 관리용. 쓰지 않는다 |

* `POST`는 바꿀 항목만 보내면 된다.
* 한글 이름이 들어가므로 본문은 UTF-8로 보낸다.
* 시간을 옮긴 뒤에는 `seeking`이 `false`가 될 때까지 기다린다.
* 주요 화면 요소는 `interfaceMinimap`(미니맵), `interfaceScore`(위쪽 점수와 시계), `interfaceScoreboard`(아래 점수판), `interfaceTimeline`, `interfaceFrames`(양옆 초상화), `interfaceReplay`, `interfaceChat`, `interfaceTarget`으로 하나씩 켜고 끈다. 나머지는 명세의 `Render`에 있다.

## 4. 카메라 고정

`POST /replay/render`에 아래 값을 보내면 카메라가 선수를 따라간다.

```json
{
  "cameraMode": "fps",
  "selectionName": "선수 이름 (riotIdGameName, 태그 제외)",
  "cameraAttached": true,
  "selectionOffset": { "x": 0, "y": 1911, "z": -1200 },
  "cameraRotation": { "x": 0, "y": 56, "z": 0 }
}
```

* `selectionOffset`은 선수 위치에서 카메라까지의 거리다. `y`가 높이다.
* `cameraRotation`은 각도다. 명세의 순서는 yaw, pitch, roll이고, `y`가 내려다보는 각도다. (90이면 수직)
* **`fps` 모드여야 한다.** `top`은 `selectionOffset`을 넣어도, `focus`는 넣지 않고 시험했을 때 선수만 선택되고 카메라는 따라가지 않았다. 이때도 응답의 `cameraAttached`는 `true`였다.
* 대상 선수는 `playerlist`에서 `team`(블루 `ORDER`, 레드 `CHAOS`)과 챔피언으로 찾는다. `championName`은 한글이므로, DB의 영문 ID와는 `rawChampionName`(예: `game_character_displayname_Viego`)의 끝부분을 비교한다. `position`(`JUNGLE`)도 있다.

## 5. 녹화

`POST /replay/recording`

```json
{
  "recording": true,
  "path": "C:\\저장할\\위치\\파일.webm",
  "codec": "webm",
  "startTime": 85,
  "endTime": 100,
  "framesPerSecond": 60,
  "enforceFrameRate": true
}
```

* 시간은 게임 시간(초)이다. `endTime`이 지나면 저절로 멈춘다. `GET`의 `recording`이 `false`가 되면 끝난 것이다.
* `codec`은 `webm`, `png`, `pngAndDepth` 중 하나다. `mp4`는 없다.
* 크기는 게임 창 크기와 같다고 명세에 적혀 있고, 시험 결과도 창 크기와 같았다. 창을 1080p로 바꾸는 것은 시험하지 않았다.
* **`enforceFrameRate`는 `true`로 쓴다.** 2560x1440, 60fps로 비교한 결과다. (2026-12-29)

| | `true` | `false` |
|---|---|---|
| 프레임 | 초당 60장, 간격 일정 | 초당 약 49장, 간격 불규칙해 끊겨 보임 |
| 길이 | **요청한 구간의 뒷부분이 잘린다.** 20초를 요청하면 약 13초, 33초를 요청하면 약 21초 | 요청한 만큼 (20초에 약 20초) |
| 첫 프레임 | 요청한 시각 | 요청보다 약 0.4초 뒤 |

* 뒷부분이 잘리므로 `endTime`을 필요한 길이의 1.7배쯤 뒤로 잡는다. 긴 녹화에서도 같은 비율인지는 확인하지 않았다. 어느 쪽이든 녹화에는 저장되는 영상 길이만큼 시간이 걸렸다.
* `true`로 녹화한 소리가 화면과 맞는지는 확인하지 않았다.
* **녹화가 시작되면 선수 선택이 풀린다.** 선수를 선택한 화면이 필요하면 `recording`이 `true`가 된 뒤 `selectionName`을 비웠다가 다시 보낸다. 앞에 2초쯤 여유를 두고 잘라낸다. 카메라를 선수에게 붙인 채 녹화할 때도 풀리는지는 확인하지 않았다.
* 용량은 20초에 약 30MB였다. 파일에 영상(VP9)과 소리(Vorbis) 트랙이 있다.

## 6. 선수 위치 얻기

선수의 지도 좌표를 바로 주는 API는 없다.

**방법 1. 한 명을 따라가기 (경로까지 그려 봄)**
4절처럼 카메라를 고정하고 `GET /replay/render`의 `cameraPosition`을 반복해서 읽는다.

```
선수 x = cameraPosition.x - selectionOffset.x
선수 z = cameraPosition.z - selectionOffset.z
```

* 여기의 `z`가 Riot 타임라인 좌표의 `y`에 해당한다. 캠프에 갔을 때의 위치가 `9_DATA_STRATEGY.md`의 캠프 좌표와 대체로 맞았다. 다만 그 좌표도 추정값이라 정확한 오차는 아직 모른다.
* 4배속으로 게임 시간 약 207초를 재생하는 동안 550번 읽었다. (게임 시간 평균 0.4초 간격)

**방법 2. 10명을 한꺼번에 (화면 위치까지만 확인)**
카메라를 맵 가운데 위에서 수직으로 내려다보게 하고 `playerlist`의 `screenPositionCenter`를 읽는다.

```json
{
  "cameraMode": "fps",
  "cameraAttached": false,
  "cameraPosition": { "x": 7500, "y": 17000, "z": 7500 },
  "cameraRotation": { "x": 0, "y": 90, "z": 0 },
  "fieldOfView": 60
}
```

* 값은 화면의 픽셀 위치다. 지도 좌표로 바꾸는 계산은 아직 만들지 않았다.
* 화면 밖에 있으면 `3.4e38`에 가까운 아주 큰 값이 나온다.
* 녹화하면서도 읽을 수 있다. 게임 시간 20초 동안 두 명의 위치를 약 400번 읽었고, 영상 속 체력바와 비교했을 때 시간 차이는 0.05초 이내였다. (2026-12-29)

## 7. 경기 정보

모두 `GET /liveclientdata/...`이고 리플레이에서 시험했다.

| API | 결과 |
|---|---|
| `playerlist` | 10명의 챔피언, 팀, 포지션, 레벨, KDA, CS, 아이템, 룬, 주문, 사망 여부, 부활 시간, 화면 위치 |
| `allgamedata` | 전체 묶음 |
| `gamestats` | 게임 시간, 맵 |
| `playerscores`, `playeritems`, `playermainrunes`, `playersummonerspells` | 한 명의 정보. `?riotId=이름#태그` 필요 (URL 인코딩) |
| `eventdata` | 이벤트 목록. **시간을 건너뛰면 그 사이의 이벤트가 빠진다** |
| `activeplayername` | `"Spectator"`만 나온다 |
| `activeplayer`, `activeplayerabilities`, `activeplayerrunes` | 리플레이에서는 지원하지 않는다 (400) |

* **CS:** 게임 화면의 점수판이 8일 때 API는 0이었고, 이후 0 → 10 → 20으로 바뀌었다. 정확한 CS가 필요하면 화면의 점수판을 읽어야 한다.
* **레벨:** 반복해서 읽으면 레벨이 오른 시각을 알 수 있다. 정확도는 읽는 간격에 달려 있으므로, 기록에는 Riot API 타임라인의 `LEVEL_UP`을 쓴다.
* **이벤트:** 15분으로 건너뛰었을 때 양 팀 킬이 25번인데 `ChampionKill`은 2건뿐이었다. 킬 시각은 Riot API 타임라인을 쓴다.
* **API에 없는 것:** 체력, 마나, 버프, 스킬 사용, 재사용 대기시간, 능력치

## 8. 미확인 목록
API 동작에 관한 것만 적는다. 녹화 운영에 관한 것은 `12_REPLAY_RECORDING.md`의 "남은 확인"에 있다.

- [ ] 클라이언트에 정보가 없고 본인도 참가하지 않은 솔로 랭크 경기의 다운로드
- [ ] 녹화하면서 `cameraPosition` 읽기 (`screenPositionCenter`는 확인함)
- [ ] `enforceFrameRate`를 켠 긴 녹화에서 잘리는 비율, 소리와 화면이 맞는지
- [ ] 방법 1의 좌표 오차 (Riot API 타임라인의 1분 간격 위치와 비교)
- [ ] 방법 2의 화면 위치를 지도 좌표로 바꾸는 계산
- [ ] 처음부터 재생했을 때 정글 캠프 처치 이벤트가 나오는지
- [ ] `POST /replay/sequence`, `/replay/particles`
- [ ] 패치가 바뀐 뒤 API가 달라지는지
