#!/bin/bash
set -euo pipefail

echo "=== JungleClear EC2 초기 설정 ==="

# 1. Java 25 설치
echo "[1/4] Java 25 설치..."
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

# 2. 앱 디렉토리 생성
echo "[2/4] 디렉토리 생성..."
sudo mkdir -p /opt/jungleclear
sudo chown ubuntu:ubuntu /opt/jungleclear

# 3. 환경변수 파일 생성
echo "[3/4] 환경변수 파일 생성..."
ENV_FILE=/opt/jungleclear/backend.env
if [ ! -f "$ENV_FILE" ]; then
  cat > "$ENV_FILE" << 'ENVEOF'
RIOT_API_KEY=여기에_riot_api_key
DB_URL=여기에_jdbc_url
DB_USERNAME=여기에_db_username
DB_PASSWORD=여기에_db_password
ENVEOF
  chmod 600 "$ENV_FILE"
  echo "  -> $ENV_FILE 생성됨. 실제 값으로 수정 필요!"
  echo "     sudo nano $ENV_FILE"
else
  echo "  -> $ENV_FILE 이미 존재, 스킵"
fi

# 4. systemd 서비스 등록
echo "[4/4] systemd 서비스 등록..."
sudo tee /etc/systemd/system/jungleclear.service > /dev/null << 'SVCEOF'
[Unit]
Description=JungleClear API Server
After=network.target

[Service]
Type=simple
User=ubuntu
WorkingDirectory=/opt/jungleclear
ExecStart=/usr/bin/java -Xms256m -Xmx512m -jar /opt/jungleclear/app.jar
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
echo "  1. sudo nano /opt/jungleclear/backend.env  <- 실제 환경변수 입력"
echo "  2. GitHub Actions에서 첫 배포 실행"
echo "  3. sudo journalctl -u jungleclear -f       <- 로그 확인"
