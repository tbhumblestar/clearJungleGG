# 5_DEPLOYMENT_ARCHITECTURE.md (JungleClear.gg 인프라 및 배포 설계서)

## 요약
- 프론트엔드는 Vercel, 백엔드와 배치는 AWS EC2, DB는 Supabase, 외부 연결은 Cloudflare Tunnel을 쓴다.
- `main`에 push하면 배포된다. 백엔드는 `backend/`나 `deploy-backend.yml`이 바뀔 때만 배포된다. `deploy/` 변경은 자동으로 반영되지 않는다.
- 이미지는 Riot CDN, 영상은 YouTube에서 직접 불러와 서버 트래픽을 줄인다.

## 조심할 것
- **배포는 서버를 재시작한다.** 실행 중인 파이프라인이 있는지 확인하고 push한다.
- 어드민 API는 `api.clearjungle.win`으로 외부에서 접근할 수 있다. `X-Admin-Key`가 유일한 방어선이다.
- Supabase 무료 플랜은 7일간 활동이 없으면 멈춘다. EC2 무료 기간도 12개월이므로 만료일을 확인한다.
- **2026-06 수정분을 처음 배포하기 전에 EC2 `backend.env`에 `ADMIN_API_KEY`가 있는지 확인한다.** 없으면 배포가 중단되거나 어드민 API가 전부 403이 된다. 나머지 확인 사항은 `11_CODE_REVIEW_2026-06.md`의 "운영 반영 시 주의"에 있다.
- 배포 전 대기 단계는 **연결이 거부될 때만** 서버가 꺼진 것으로 보고 바로 진행한다. 응답이 늦거나 오류면 실행 중일 수 있다고 보고 계속 기다린다.
- 여기서 "서버"는 백엔드 서비스다. EC2 자체가 꺼져 있으면 Runner도 멈춰 배포 작업이 시작되지 않는다.
- 프론트엔드는 Vercel에 배포한 적이 있지만 지금은 내려가 있다 (2026-12-27 개발자 확인).
- 파이프라인은 약 62분 걸린 기록이 있다 (2026-04-25). 시작 직후에 push하면 60분 제한에 걸려 배포가 실패할 수 있다.
- JVM 옵션은 `ec2-setup.sh` 기준이다. EC2에 반영됐는지는 확인하지 않았다.
- **2026-06 수정분은 `main`에 있지만 아직 서버에 배포되지 않았다 (2026-12-29 기준).** 2026-12-27 배포는 빌드까지 성공했고, 배포 단계가 EC2의 Runner를 24시간 기다리다 취소됐다. EC2와 Runner가 켜져 있는지 확인한 뒤 다시 실행한다.
- 배포 순서는 2026-06 수정분 기준이다. 정본은 `.github/workflows/deploy-backend.yml`이다.
- EC2의 실제 OS 버전은 확인하지 않았다 (BACKLOG-015).

## 목차
- [1. 전체 시스템 아키텍처 (System Architecture)](#1-전체-시스템-아키텍처-system-architecture)
- [2. 인프라 요소별 상세 구성](#2-인프라-요소별-상세-구성)
- [3. 트래픽 오프로딩 (Traffic Offloading) 전략](#3-트래픽-오프로딩-traffic-offloading-전략)
- [4. CI/CD 파이프라인 요약](#4-cicd-파이프라인-요약)

---

## 1. 전체 시스템 아키텍처 (System Architecture)
초기 운영 비용 최소화(Zero-Cost)와 트래픽 분산 처리에 최적화된 하이브리드 클라우드 아키텍처를 채택합니다.

* **Frontend:** Next.js (App Router) → **Vercel (Hobby/Free Tier)** ✅ 배포 구성 완료 (현재 내려가 있음, 2026-12-27)
* **Backend / Batch:** Spring WebFlux (Kotlin) → **AWS EC2 (Free Tier, t2.micro)** ✅ 배포 완료
  * 배치 스케줄러(Riot API 데이터 수집)도 동일 서버에서 Spring Scheduler로 구동
  * Kotlin Coroutines + WebClient로 넌블로킹 대량 API 호출
* **Database:** PostgreSQL → **Supabase (Free Tier)** ✅ 운영 중
* **Network:** Cloudflare Tunnel → **HTTPS 자동 처리** ✅ 구축 완료
* **Domain:** `clearjungle.win` (Cloudflare 관리) ✅ 등록 완료
* **Media Hosting:**
  * 이미지: Riot Data Dragon CDN
  * 동영상: YouTube Iframe API

---

## 2. 인프라 요소별 상세 구성

### A. 프론트엔드 (Vercel) ✅
* **역할:** Next.js 애플리케이션 호스팅, SSR/SSG 렌더링, Edge Network를 통한 정적 자원(HTML, JS, CSS) 배포.
* **배포 방식 (CI/CD):**
  * 모노레포(`clearJungleGG`) 구조. Vercel의 **Root Directory를 `frontend`로 설정**.
  * `main` 브랜치에 Push/Merge 발생 시 Vercel에서 자동으로 빌드 및 무중단 배포 수행.
  * PR(Pull Request) 생성 시 Preview URL 자동 생성.
* **네트워크 전략:** 외부 에셋(라이엇 이미지, 유튜브 영상)에 대한 트래픽을 프론트엔드 서버가 부담하지 않으므로, Vercel의 무료 티어(Hobby) 대역폭 한도 내에서 대규모 사용자 수용 가능.

### B. 백엔드 및 배치 파이프라인 (AWS EC2 Free Tier) ✅
* **역할:** Riot API 데이터 수집 배치 작업과 어드민 API 처리. 프론트엔드용 공개 API(`GET /api/v1/champions` 등)는 Phase 4에서 추가한다.
* **인스턴스:** t2.micro (1 vCPU, 1GB RAM), Ubuntu 26.04 LTS — Free Tier 12개월 무료.
* **런타임:** Oracle JDK 25, JVM 옵션 `-Xms256m -Xmx512m -XX:MaxMetaspaceSize=160m -XX:MaxDirectMemorySize=64m` (정본: `deploy/ec2-setup.sh`)
* **Elastic IP:** 할당 완료 (고정 퍼블릭 IP). 접속 정보는 `DEV_GUIDE.md` 참고.
* **접속:** `DEV_GUIDE.md` 참고 (접속 정보는 gitignore 대상 파일에서 관리)
* **배치 스케줄러:** Spring Scheduler(@Scheduled)로 동일 서버에서 주기적 실행.
* **핵심 로직 (Riot Data Pipeline):**
  1. 매일 01시 KST에 전날 매치 데이터 수집 (Spring Scheduler).
  2. 천상계 유저 풀(~1,000명) → 매치 ID → 매치 상세 → 타임라인 분석 순차 처리.
  3. 순수성 검증 통과한 풀캠프 클리어 기록 + 챔피언 통계/상성 데이터를 Supabase(DB)에 저장.
* **앱 배포 구조:**
  * JAR 위치: `/opt/jungleclear/app.jar`
  * 환경변수: `/opt/jungleclear/backend.env` (전체 목록은 `0_MASTER_GUIDE.md`의 "환경 변수")
  * 서비스: `jungleclear.service` (systemd, 자동 시작/재시작)
  * 로그 확인: `sudo journalctl -u jungleclear -f`

### C. 네트워크 및 도메인 (Cloudflare Tunnel) ✅
* **도메인:** `clearjungle.win` (Cloudflare에서 관리)
* **터널 상태:** `cloudflared` 데몬이 EC2 내 서비스로 등록, Healthy 상태 유지.
* **라우팅:**
  * `https://api.clearjungle.win` → Cloudflare Tunnel → `EC2 localhost:8080`
* **HTTPS:** Cloudflare가 SSL 종단 처리. EC2에서 별도 인증서 관리 불필요.
* **보안:** EC2 보안 그룹에 인바운드 포트를 열 필요 없음. Tunnel이 아웃바운드로 Cloudflare에 연결하는 구조.

### D. 데이터베이스 (Supabase) ✅
* **역할:** 챔피언 메타데이터, 유저 기록, 리더보드 등 영구 데이터 저장.
* **선택 이유:** PostgreSQL 기반이며, 토이 프로젝트에 충분한 무료 티어 용량과 연결(Connection) 풀 제공.
* **주의:** Free Tier는 7일간 활동이 없으면 프로젝트가 일시 중지(pause)됨. 대시보드에서 수동 Restore 필요.

---

## 3. 트래픽 오프로딩 (Traffic Offloading) 전략
대용량 미디어 트래픽을 외부 CDN으로 넘겨 서버 요금 폭탄을 방지합니다.

1. **이미지 (Riot Data Dragon):** API 응답 시 `https://ddragon.leagueoflegends.com/...` 형태의 완성된 URL만 전달. 프론트엔드는 이를 그대로 렌더링.
2. **동영상 (YouTube):** API 응답 시 `youtubeVideoId`만 전달. 프론트엔드는 Google 유튜브 서버에서 Iframe으로 직접 스트리밍.

---

## 4. CI/CD 파이프라인 요약

### Frontend (Vercel) ✅
`main` 브랜치에 Push/Merge 시 Vercel이 자동 빌드 및 배포.

### Backend (GitHub Actions + Self-Hosted Runner) ✅
EC2 보안 그룹의 인바운드 포트를 열지 않기 위해 **Self-Hosted Runner** 방식을 채택.

**트리거 조건:**
* `main` 브랜치 Push 시 `backend/**` 또는 `.github/workflows/deploy-backend.yml` 변경이 있을 때 자동 실행
* `workflow_dispatch`로 수동 트리거 가능

**동작 원리:**

Self-Hosted Runner는 EC2 내부에서 GitHub 쪽으로 **HTTPS 아웃바운드 연결을 유지**하면서 새 job이 할당되기를 대기한다. GitHub이 EC2로 접속하는 것이 아니라, EC2가 GitHub에 연결을 걸어두는 방식이므로 **EC2 인바운드 포트를 열 필요가 없다.**

```
1. 개발자가 main 브랜치에 Push
2. GitHub Actions가 Build job 실행 (GitHub이 제공하는 ubuntu 서버)
   ├─ 코드 Checkout
   ├─ Java 25 설정
   ├─ ./gradlew check bootJar (테스트 + 빌드)
   └─ JAR 아티팩트를 GitHub에 업로드
3. Build 완료 → Deploy job이 큐에 등록
4. EC2의 Self-Hosted Runner가 HTTPS 롱커넥션으로 이를 감지
5. Discord "배포 시작" 알림 전송
6. 파이프라인이 실행 중이면 끝날 때까지 대기 (최대 60분, 넘으면 배포 중단. 백엔드가 꺼져 있으면 바로 진행)
7. Runner가 JAR 아티팩트를 GitHub에서 다운로드
8. systemctl stop → 이전 JAR 백업 → JAR 교체 → systemctl start
9. 헬스체크 (실패하면 이전 JAR로 롤백)
10. Discord "배포 완료" 또는 "배포 실패" 알림 전송
```

**배포 전략:** t2.micro(1GB RAM)의 메모리 제약으로 무중단 배포 불가. **다운타임 허용 방식** (서비스 중지 → 교체 → 시작, 약 10~20초).

**Self-Hosted Runner:**
* 설치 위치: `/opt/actions-runner`
* 서비스: `actions.runner.tbhumblestar-clearJungleGG.jungleclear-ec2.service` (systemd)
* EC2 재부팅 시 자동 시작

**알림:** 배포 시작/완료/실패 시 Discord Webhook으로 알림 전송. Webhook URL은 GitHub Secrets(`DISCORD_DEPLOY_WEBHOOK_URL`)에 저장.

**워크플로우 파일:** `.github/workflows/deploy-backend.yml`
