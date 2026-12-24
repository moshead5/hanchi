#!/usr/bin/env bash
# 지난번 뒤에 바뀐 내용(MySQL 바이너리 로그)을 암호화해서 다른 곳에 올린다. 5분마다 실행한다. 설명: docs/backup.md
set -euo pipefail
cd "$(dirname "$0")"
source ./lib.sh

[ -f rclone.conf ] || { echo "먼저 ./backup/offsite-setup.sh 로 올릴 곳을 정하세요." >&2; exit 1; }
mkdir -p "$dir"
exec 8> "$dir/.binlog.lock"
flock -w 240 8 || { echo "앞의 전송이 끝나지 않았습니다." >&2; exit 1; }
stage=$(mktemp -d "$dir/.binlog.XXXXXX")
trap 'rm -rf "${stage:?}"' EXIT

started=$(date +%s)
uuid=$(db "$container" <<< 'SELECT @@server_uuid')
target=offsite:binlog/$uuid

# 쓰는 중인 파일은 옮길 수 없으므로 새 파일로 넘긴다. 처음 두 줄은 머리말이라, 그것뿐이면 바뀐 것이 없다.
current=$(db "$container" <<< 'SHOW BINARY LOGS' | tail -n 1 | cut -f1)
if [ "$(db "$container" <<< "SHOW BINLOG EVENTS IN '$current' LIMIT 3" | wc -l)" -gt 2 ]; then
  db "$container" <<< 'FLUSH BINARY LOGS'
fi

# 번호 순서대로 올리고 실패하면 멈추므로, 마지막으로 올린 번호 다음부터 보내면 빠지는 것이 없다.
last=$(offsite_list "$target" | tail -n 1)
last=${last%.gz}
closed=$(db "$container" <<< 'SHOW BINARY LOGS' | sed '$d')
while IFS=$'\t' read -r name size _; do
  [ -n "$name" ] && [[ "$name" > "$last" ]] || continue
  docker exec "$container" cat "/var/lib/mysql/$name" > "$stage/$name"
  [ "$(stat -c %s "$stage/$name")" = "$size" ] || { echo "$name 을 끝까지 읽지 못했습니다." >&2; exit 1; }
  gzip "$stage/$name"
  offsite moveto "$stage/$name.gz" "$target/$name.gz"
  echo "변경 기록 올림: $name ($size바이트)"
done <<< "$closed"

# 이 시각까지의 거래는 디스크가 고장 나도 되살릴 수 있다.
write_metric binlog hanchi_binlog_safe_until_timestamp_seconds "디스크가 고장 나도 이 시각까지의 거래는 되살릴 수 있다" "$started"
