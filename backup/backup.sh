#!/usr/bin/env bash
# 운영 DB를 파일로 백업하고, 다른 곳에 올린 뒤, 그 백업을 실제로 복구해 돈이 맞는지 확인한다.
# 운영 DB는 읽기만 한다. 설명: docs/backup.md
set -euo pipefail
cd "$(dirname "$0")"
umask 077

container=${DB_CONTAINER:-hanchi-mysql}
dir=${BACKUP_DIR:-$(cd ../.. && pwd)/hanchi-backup}
keep_days=14
offsite_keep_days=90

mkdir -p "$dir"
exec 9> "$dir/.lock"
flock -n 9 || { echo "다른 백업이 진행 중입니다." >&2; exit 1; }

name="hanchi-$(TZ=Asia/Seoul date +%Y%m%d-%H%M%S).sql.gz"
part="$dir/$name.part"
trap 'rm -f "$part"' EXIT

# 백업 직전의 건수를 파일 첫 줄에 적는다. 모두 지워지지 않는 기록이라, 복구한 DB의 건수가 이보다 적으면 빠진 것이다.
counts=$(docker exec -i "$container" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -N hanchi' <<'SQL'
SELECT CONCAT('member=', (SELECT COUNT(*) FROM member),
              ' account=', (SELECT COUNT(*) FROM account),
              ' ledger_transaction=', (SELECT COUNT(*) FROM ledger_transaction),
              ' ledger_entry=', (SELECT COUNT(*) FROM ledger_entry));
SQL
)

# --single-transaction: 송금을 막지 않고, 시작한 순간의 상태 그대로 읽는다.
{
  echo "-- hanchi-backup $counts"
  docker exec "$container" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot \
    --single-transaction --quick --routines --triggers --events --no-tablespaces --set-gtid-purged=OFF hanchi'
} | gzip > "$part"

# 중간에 끊긴 파일에는 이 마지막 줄이 없다.
if ! gzip -dc "$part" | tail -n 1 | grep -q '^-- Dump completed'; then
  echo "백업이 끝까지 저장되지 않았습니다." >&2
  exit 1
fi
mv "$part" "$dir/$name"
echo "백업: $dir/$name ($(du -h "$dir/$name" | cut -f1))"

if [ -f rclone.conf ]; then
  rclone --config rclone.conf copy "$dir/$name" offsite:
  echo "다른 곳에 올림: $name"
  ./restore-check.sh "offsite:$name"
  rclone --config rclone.conf delete --min-age "${offsite_keep_days}d" --include 'hanchi-*.sql.gz' offsite:
else
  echo "주의: 백업이 이 디스크에만 있습니다. ./backup/offsite-setup.sh 로 올릴 곳을 정하세요." >&2
  ./restore-check.sh "$dir/$name"
fi

# 여기까지 성공했을 때만 오래된 백업을 지우고, 모니터링에 성공한 시각을 남긴다.
find "$dir" -maxdepth 1 -name 'hanchi-*.sql.gz' -mtime "+$keep_days" -delete

metric=../monitoring/textfile/backup.prom
{
  echo '# HELP hanchi_backup_last_success_timestamp_seconds 백업과 복구 확인까지 모두 성공한 마지막 시각'
  echo '# TYPE hanchi_backup_last_success_timestamp_seconds gauge'
  echo "hanchi_backup_last_success_timestamp_seconds $(date +%s)"
} > "$metric.tmp"
chmod 644 "$metric.tmp"
mv "$metric.tmp" "$metric"
