#!/usr/bin/env bash
# 매일 새벽 4시(한국 시간)의 백업과 5분마다의 변경 기록 전송을 등록한다. 여러 번 실행해도 된다.
set -euo pipefail
cd "$(dirname "$0")"

# service 이름 설명 스크립트 제한시간
service() {
  sudo tee "/etc/systemd/system/$1.service" > /dev/null <<UNIT
[Unit]
Description=$2
After=docker.service

[Service]
Type=oneshot
User=$(id -un)
ExecStart="$PWD/$3"
TimeoutStartSec=$4
UNIT
}

service hanchi-backup "한치 DB 백업과 복구 확인" backup.sh 1h
# Persistent: 그 시각에 서버가 꺼져 있었으면 켜진 뒤에 실행한다.
sudo tee /etc/systemd/system/hanchi-backup.timer > /dev/null <<'UNIT'
[Unit]
Description=한치 DB 백업(매일 04:00)

[Timer]
OnCalendar=*-*-* 04:00:00 Asia/Seoul
Persistent=true

[Install]
WantedBy=timers.target
UNIT

service hanchi-binlog "한치 DB 변경 기록 전송" ship-binlog.sh 10m
# AccuracySec: 기본값은 최대 1분까지 늦게 실행한다.
sudo tee /etc/systemd/system/hanchi-binlog.timer > /dev/null <<'UNIT'
[Unit]
Description=한치 DB 변경 기록 전송(5분마다)

[Timer]
OnCalendar=*:0/5
AccuracySec=1s

[Install]
WantedBy=timers.target
UNIT

sudo systemctl daemon-reload
sudo systemctl enable --now hanchi-backup.timer
if [ -f rclone.conf ]; then
  sudo systemctl enable --now hanchi-binlog.timer
else
  echo "주의: 올릴 곳이 없어 변경 기록은 보내지 않습니다. ./backup/offsite-setup.sh 를 실행한 뒤 다시 등록하세요." >&2
fi
systemctl list-timers 'hanchi-*' --no-pager
