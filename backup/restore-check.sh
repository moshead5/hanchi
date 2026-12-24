#!/usr/bin/env bash
# 백업을 임시 MySQL에 복구하고 돈이 맞는지 확인한다. 운영 DB에는 접속하지 않는다.
# 사용법: ./backup/restore-check.sh [백업 파일 | offsite:파일이름]   비우면 이 서버의 최신 백업
set -euo pipefail
cd_from=$PWD
cd "$(dirname "$0")"

dir=${BACKUP_DIR:-$(cd ../.. && pwd)/hanchi-backup}
file=${1:-$(find "$dir" -maxdepth 1 -name 'hanchi-*.sql.gz' | sort | tail -n 1)}
[ -n "$file" ] || { echo "백업이 없습니다: $dir" >&2; exit 1; }
case $file in
  /* | offsite:*) ;;
  *) file="$cd_from/$file" ;;
esac

read_backup() {
  case $file in
    offsite:*) rclone --config rclone.conf cat "$file" ;;
    *) cat "$file" ;;
  esac | gzip -dc
}

# 네트워크가 없는 1회용 컨테이너. 끝나면 데이터까지 지워진다.
temp=hanchi-restore-check
remove_temp() { docker rm -f -v "$temp" > /dev/null 2>&1 || true; }
remove_temp
trap remove_temp EXIT
started=$SECONDS
# 버릴 DB이므로 디스크에 매번 확정하지 않는다. 같은 디스크를 쓰는 운영 DB를 덜 방해한다.
docker run -d --rm --name "$temp" --network none --memory 1g \
  -e MYSQL_ALLOW_EMPTY_PASSWORD=yes -e MYSQL_DATABASE=hanchi mysql:8.4 \
  --skip-log-bin --innodb-flush-log-at-trx-commit=0 --innodb-doublewrite=OFF --performance-schema=OFF > /dev/null

# 처음 켤 때 잠깐 뜨는 준비용 서버는 TCP를 받지 않으므로 127.0.0.1로 확인한다.
for _ in $(seq 120); do
  docker exec "$temp" mysqladmin ping -h 127.0.0.1 --silent > /dev/null 2>&1 && ready=1 && break
  sleep 1
done
[ -n "${ready:-}" ] || { echo "임시 MySQL이 켜지지 않았습니다." >&2; exit 1; }

query() { docker exec -i "$temp" mysql -N --default-character-set=utf8mb4 hanchi; }

read_backup | query
echo "복구: $file ($((SECONDS - started))초)"

# 빈 DB도 돈은 맞으므로, 백업할 때 적어 둔 건수가 모두 들어왔는지부터 본다.
header=$(read_backup | sed -n '1s/^-- hanchi-backup //p')
[ -n "$header" ] || { echo "backup.sh로 만든 백업이 아닙니다." >&2; exit 1; }
for item in $header; do
  table=${item%%=*}
  expected=${item#*=}
  actual=$(echo "SELECT COUNT(*) FROM $table" | query)
  echo "건수: $table $actual (백업 직전 $expected)"
  [ "$actual" -ge "$expected" ] || { echo "복구한 $table 건수가 모자랍니다." >&2; exit 1; }
done

result=$(query < ../loadtest/verify.sql)
echo "$result"
if ! awk -F'\t' 'NF == 2 { checks++; if ($2 != 0) broken = 1 } END { exit !(checks && !broken) }' <<< "$result"; then
  echo "복구한 DB의 돈이 맞지 않습니다." >&2
  exit 1
fi
echo "복구 확인 완료: 돈이 모두 맞습니다."
