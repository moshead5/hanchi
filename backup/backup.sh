#!/usr/bin/env bash
# 운영 DB를 파일로 백업하고, 다른 곳에 올린 뒤, 그 백업을 실제로 복구해 돈이 맞는지 확인한다.
# 운영 DB의 데이터는 읽기만 한다. 설명: docs/backup.md
set -euo pipefail
cd "$(dirname "$0")"
source ./lib.sh

keep_days=14
offsite_keep_days=90

mkdir -p "$dir"
exec 9> "$dir/.lock"
flock -n 9 || { echo "다른 백업이 진행 중입니다." >&2; exit 1; }

name="hanchi-$(TZ=Asia/Seoul date +%Y%m%d-%H%M%S).sql.gz"
part="$dir/$name.part"
trap 'rm -f "${part:?}"' EXIT

dump "$container" "$part" with-binlog
mv "$part" "$dir/$name"
echo "백업: $dir/$name ($(du -h "$dir/$name" | cut -f1))"

if [ -f rclone.conf ]; then
  previous=$(offsite_list --include '/hanchi-*.sql.gz' offsite: | tail -n 1)
  offsite copy "$dir/$name" offsite:
  echo "다른 곳에 올림: $name"
  ./restore-check.sh "offsite:$name"

  # 바로 앞 백업에 그 뒤의 변경 기록을 이어 붙여, 방금 백업한 거래까지 모두 되살아나는지 확인한다.
  ./ship-binlog.sh
  server=$(backup_field "$dir/$name" hanchi-server)
  if [ -n "$previous" ] && [ "$(backup_field "offsite:$previous" hanchi-server)" = "$server" ]; then
    ./restore-check.sh --to-latest --expect "$(backup_field "$dir/$name" hanchi-backup)" "offsite:$previous"
  else
    echo "변경 기록 확인은 다음 백업부터 합니다. 이 서버에서 만든 앞 백업이 없습니다."
  fi

  offsite delete --min-age "${offsite_keep_days}d" --include '/hanchi-*.sql.gz' offsite:
  offsite delete --min-age "${keep_days}d" --include '/binlog/**' offsite:
else
  echo "주의: 백업이 이 디스크에만 있습니다. ./backup/offsite-setup.sh 로 올릴 곳을 정하세요." >&2
  ./restore-check.sh "$dir/$name"
fi

# 여기까지 성공했을 때만 오래된 백업을 지우고, 모니터링에 성공한 시각을 남긴다.
find "$dir" -maxdepth 1 -name 'hanchi-*.sql.gz' -mtime "+$keep_days" -delete
write_metric backup hanchi_backup_last_success_timestamp_seconds "백업과 복구 확인까지 모두 성공한 마지막 시각" "$(date +%s)"
