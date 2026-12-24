#!/usr/bin/env bash
# 백업을 올릴 Cloudflare R2를 연결한다. 백업은 이 서버에서 암호화한 뒤 올린다. 준비물: docs/backup.md
set -euo pipefail
cd "$(dirname "$0")"
umask 077

command -v rclone > /dev/null || { echo "먼저 설치하세요: sudo apt install rclone" >&2; exit 1; }
# 암호를 새로 만들면 이미 올린 백업을 열 수 없다.
[ ! -e rclone.conf ] || { echo "이미 연결되어 있습니다: backup/rclone.conf" >&2; exit 1; }

read -rp "S3 API 주소(https://...r2.cloudflarestorage.com): " endpoint
read -rp "버킷 이름: " bucket
read -rp "Access Key ID: " key_id
read -rsp "Secret Access Key(화면에 안 보임): " secret; echo
read -rsp "백업 암호(처음이면 그냥 Enter, 예전 백업을 열 때는 그때의 암호): " password; echo
if [ -z "$password" ]; then
  password=$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')
  created=1
fi

trap 'rm -f rclone.conf.new' EXIT
cat > rclone.conf.new <<CONF
[r2]
type = s3
provider = Cloudflare
access_key_id = $key_id
secret_access_key = $secret
endpoint = ${endpoint%/}
acl = private
no_check_bucket = true

[offsite]
type = crypt
remote = r2:$bucket
filename_encryption = off
directory_name_encryption = false
password = $(printf '%s' "$password" | rclone obscure -)
CONF

# 올리고, 읽고, 지울 수 있는지 확인한 뒤에만 저장한다.
echo ok | rclone --config rclone.conf.new rcat offsite:connection-test
[ "$(rclone --config rclone.conf.new cat offsite:connection-test)" = ok ]
rclone --config rclone.conf.new deletefile offsite:connection-test
# 예전 암호가 틀렸으면 여기서 멈춘다. 그대로 두면 복구할 때에야 알게 된다.
latest=$(rclone --config rclone.conf.new lsf --include 'hanchi-*.sql.gz' offsite: | sort | tail -n 1)
if [ -n "$latest" ] && ! rclone --config rclone.conf.new cat --count 1 "offsite:$latest" > /dev/null; then
  echo "버킷에 있는 백업을 이 암호로 열 수 없습니다. 그때의 백업 암호를 넣어 주세요." >&2
  exit 1
fi
mv rclone.conf.new rclone.conf
echo "연결했습니다."

if [ -n "${created:-}" ]; then
  echo
  echo "백업 암호: $password"
  echo "지금 비밀번호 관리 앱에 저장하세요. 이 서버의 디스크가 고장 나면 이 암호 없이는 백업을 열 수 없습니다."
fi
