#!/usr/bin/env bash
# 매일 새벽 4시(한국 시간)에 backup.sh를 실행하게 등록한다. 여러 번 실행해도 된다.
set -euo pipefail
cd "$(dirname "$0")"

sudo tee /etc/systemd/system/hanchi-backup.service > /dev/null <<UNIT
[Unit]
Description=한치 DB 백업과 복구 확인
After=docker.service

[Service]
Type=oneshot
User=$(id -un)
ExecStart="$PWD/backup.sh"
TimeoutStartSec=1h
UNIT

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

sudo systemctl daemon-reload
sudo systemctl enable --now hanchi-backup.timer
systemctl list-timers hanchi-backup.timer --no-pager
