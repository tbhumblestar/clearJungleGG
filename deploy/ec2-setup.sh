#!/bin/bash
set -euo pipefail

echo "=== JungleClear EC2 초기 설정 ==="

# 1. Java 25 설치
echo "[1/6] Java 25 설치..."
if java -version 2>&1 | grep -q "25"; then
  echo "  -> Java 25 이미 설치됨, 스킵"
else
  sudo apt-get update -qq
  sudo apt-get install -y wget
  wget -q https://download.oracle.com/java/25/latest/jdk-25_linux-x64_bin.deb -O /tmp/jdk25.deb
  sudo dpkg -i /tmp/jdk25.deb
  rm /tmp/jdk25.deb
  echo "  -> $(java -version 2>&1 | head -1)"
fi

# 2. 스왑 생성 (t2.micro 1GB — JVM + cloudflared + Actions 러너 동시 상주 시 OOM 방지)
echo "[2/6] 스왑 설정..."
if swapon --show | grep -q "/swapfile"; then
  echo "  -> 스왑 이미 설정됨, 스킵"
else
  sudo fallocate -l 2G /swapfile
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile
  sudo swapon /swapfile
  if ! grep -q "/swapfile" /etc/fstab; then
    echo "/swapfile none swap sw 0 0" | sudo tee -a /etc/fstab > /dev/null
  fi
  echo "  -> 2GB 스왑 생성 완료"
fi

# 3. journald 디스크 사용량 상한 (8GB EBS 잠식 방지)
echo "[3/6] journald 상한 설정..."
sudo mkdir -p /etc/systemd/journald.conf.d
sudo tee /etc/systemd/journald.conf.d/jungleclear.conf > /dev/null << 'JNLEOF'
[Journal]
SystemMaxUse=500M
JNLEOF
sudo systemctl restart systemd-journald
echo "  -> SystemMaxUse=500M 적용"

# 4. 앱 디렉토리 생성
echo "[4/6] 디렉토리 생성..."
sudo mkdir -p /opt/jungleclear
sudo chown ubuntu:ubuntu /opt/jungleclear

# 5. 환경변수 파일 생성
echo "[5/6] 환경변수 파일 생성..."
ENV_FILE=/opt/jungleclear/backend.env
if [ ! -f "$ENV_FILE" ]; then
  cat > "$ENV_FILE" << 'ENVEOF'
RIOT_API_KEY=여기에_riot_api_key
DB_URL=여기에_jdbc_url
DB_USERNAME=여기에_db_username
DB_PASSWORD=여기에_db_password
# 어드민 API 인증 키 — 미설정 시 어드민 API 전체가 403으로 차단됨 (fail-close)
ADMIN_API_KEY=여기에_강력한_랜덤_키
# Swagger는 기본 비활성 — 디버깅 시에만 true로 변경
SWAGGER_ENABLED=false
# Discord 알림 (선택)
DISCORD_WEBHOOK_URL=
ENVEOF
  chmod 600 "$ENV_FILE"
  echo "  -> $ENV_FILE 생성됨. 실제 값으로 수정 필요!"
  echo "     sudo nano $ENV_FILE"
else
  echo "  -> $ENV_FILE 이미 존재, 스킵 (ADMIN_API_KEY/SWAGGER_ENABLED 항목이 있는지 확인할 것)"
fi

# 6. systemd 서비스 등록
echo "[6/6] systemd 서비스 등록..."
sudo tee /etc/systemd/system/jungleclear.service > /dev/null << 'SVCEOF'
[Unit]
Description=JungleClear API Server
After=network.target

[Service]
Type=simple
User=ubuntu
WorkingDirectory=/opt/jungleclear
# 힙 외 메모리(Metaspace, Netty 다이렉트 버퍼) 상한을 명시해 1GB 박스에서 예산 초과 방지
ExecStart=/usr/bin/java -Xms256m -Xmx512m -XX:MaxMetaspaceSize=160m -XX:MaxDirectMemorySize=64m -jar /opt/jungleclear/app.jar
EnvironmentFile=/opt/jungleclear/backend.env
Restart=always
RestartSec=10
StandardOutput=journal
StandardError=journal

[Install]
WantedBy=multi-user.target
SVCEOF

sudo systemctl daemon-reload
sudo systemctl enable jungleclear
echo "  -> jungleclear.service 등록 완료"

echo ""
echo "=== 설정 완료 ==="
echo "다음 단계:"
echo "  1. sudo nano /opt/jungleclear/backend.env  <- 실제 환경변수 입력 (ADMIN_API_KEY 필수)"
echo "  2. GitHub Actions에서 첫 배포 실행"
echo "  3. sudo journalctl -u jungleclear -f       <- 로그 확인"
echo ""
echo "※ 기존 박스에 재적용하는 경우: systemd 유닛이 갱신되었으므로"
echo "   sudo systemctl daemon-reload && sudo systemctl restart jungleclear 필요"
