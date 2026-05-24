# 5_DEPLOYMENT_ARCHITECTURE.md (JungleClear.gg 인프라 및 배포 설계서)

## 1. 전체 시스템 아키텍처 (System Architecture)
초기 운영 비용 최소화(Zero-Cost)와 트래픽 분산 처리에 최적화된 하이브리드 클라우드 아키텍처를 채택합니다.

* **Frontend:** Next.js (App Router) → **Vercel (Hobby/Free Tier)** ✅ 배포 완료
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
* **역할:** 프론트엔드 API 요청 처리(`GET /api/v1/champions` 등) 및 Riot API 데이터 수집 배치 작업.
* **인스턴스:** t2.micro (1 vCPU, 1GB RAM), Ubuntu 26.04 LTS — Free Tier 12개월 무료.
* **런타임:** OpenJDK 25, JVM 옵션 `-Xms256m -Xmx512m`
* **Elastic IP:** 할당 완료 (고정 퍼블릭 IP). 접속 정보는 `DEV_GUIDE.md` 참고.
* **접속:** `DEV_GUIDE.md` 참고 (접속 정보는 gitignore 대상 파일에서 관리)
* **배치 스케줄러:** Spring Scheduler(@Scheduled)로 동일 서버에서 주기적 실행.
* **핵심 로직 (Riot Data Pipeline):**
  1. 매일 01시 KST에 전날 매치 데이터 수집 (Spring Scheduler).
  2. 천상계 유저 풀(~1,000명) → 매치 ID → 매치 상세 → 타임라인 분석 순차 처리.
  3. 순수성 검증 통과한 풀캠프 클리어 기록 + 챔피언 통계/상성 데이터를 Supabase(DB)에 저장.
* **앱 배포 구조:**
  * JAR 위치: `/opt/jungleclear/app.jar`
  * 환경변수: `/opt/jungleclear/backend.env` (DB_URL, DB_USERNAME, DB_PASSWORD, RIOT_API_KEY)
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
* `main` 브랜치 Push 시 `backend/**` 경로 변경이 있을 때 자동 실행
* `workflow_dispatch`로 수동 트리거 가능

**동작 원리:**

Self-Hosted Runner는 EC2 내부에서 GitHub 쪽으로 **HTTPS 아웃바운드 연결을 유지**하면서 새 job이 할당되기를 대기한다. GitHub이 EC2로 접속하는 것이 아니라, EC2가 GitHub에 연결을 걸어두는 방식이므로 **EC2 인바운드 포트를 열 필요가 없다.**

```
1. 개발자가 main 브랜치에 Push
2. GitHub Actions가 Build job 실행 (GitHub이 제공하는 ubuntu 서버)
   ├─ 코드 Checkout
   ├─ Java 25 설정
   ├─ ./gradlew bootJar (빌드)
   └─ JAR 아티팩트를 GitHub에 업로드
3. Build 완료 → Deploy job이 큐에 등록
4. EC2의 Self-Hosted Runner가 HTTPS 롱커넥션으로 이를 감지
5. Runner가 JAR 아티팩트를 GitHub에서 다운로드
6. Discord "배포 시작" 알림 전송
7. systemctl stop → JAR 교체 → systemctl start
8. Discord "배포 완료" 알림 전송
```

**배포 전략:** t2.micro(1GB RAM)의 메모리 제약으로 무중단 배포 불가. **다운타임 허용 방식** (서비스 중지 → 교체 → 시작, 약 10~20초).

**Self-Hosted Runner:**
* 설치 위치: `/opt/actions-runner`
* 서비스: `actions.runner.tbhumblestar-clearJungleGG.jungleclear-ec2.service` (systemd)
* EC2 재부팅 시 자동 시작

**알림:** 배포 시작/완료/실패 시 Discord Webhook으로 알림 전송. Webhook URL은 GitHub Secrets(`DISCORD_DEPLOY_WEBHOOK_URL`)에 저장.

**워크플로우 파일:** `.github/workflows/deploy-backend.yml`
