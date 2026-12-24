#!/usr/bin/env bash
# 백업을 임시 MySQL에 복구하고 돈이 맞는지 확인한다. 운영 DB에는 접속하지 않는다.
# 사용법: ./backup/restore-check.sh [옵션] [백업 파일 | offsite:파일이름]
#   파일을 비우면 최신 백업. --to-latest면 다른 곳에 올린 백업, 아니면 이 서버의 백업에서 고른다.
#   --to-latest     백업 뒤의 변경 기록까지 이어서 되살린다.
#   --save 파일     되살린 DB를 새 백업 파일로 저장한다. 실제 복구에 쓴다.
#   --expect 건수   되살린 건수가 이보다 적으면 실패로 처리한다. backup.sh가 쓴다.
set -euo pipefail
cd_from=$PWD
cd "$(dirname "$0")"
source ./lib.sh

to_latest='' save='' expect='' file=''
while [ $# -gt 0 ]; do
  case $1 in
    --to-latest) to_latest=1 ;;
    --save) save=$2; shift ;;
    --expect) expect=$2; shift ;;
    -*) echo "모르는 옵션입니다: $1" >&2; exit 1 ;;
    *) file=$1 ;;
  esac
  shift
done
if [ -z "$file" ] && [ -n "$to_latest" ]; then
  file=$(offsite_list --include '/hanchi-*.sql.gz' offsite: | tail -n 1)
  file=${file:+offsite:$file}
elif [ -z "$file" ]; then
  file=$(find "$dir" -maxdepth 1 -name 'hanchi-*.sql.gz' | sort | tail -n 1)
fi
[ -n "$file" ] || { echo "백업이 없습니다." >&2; exit 1; }
case $file in /* | offsite:*) ;; *) file="$cd_from/$file" ;; esac
case $save in /* | '') ;; *) save="$cd_from/$save" ;; esac

# 네트워크가 없는 1회용 컨테이너. 끝나면 데이터까지 지워진다.
temp=hanchi-restore-check
remove_temp() { docker rm -f -v "$temp" > /dev/null 2>&1 || true; }
remove_temp
logs=$(mktemp -d)
trap 'remove_temp; rm -rf "${logs:?}"' EXIT
started=$SECONDS
# 버릴 DB이므로 디스크에 매번 확정하지 않는다. 같은 디스크를 쓰는 운영 DB를 덜 방해한다.
# server-id가 운영(1)과 같으면 MySQL이 자기가 만든 변경 기록으로 보고 건너뛴다.
docker run -d --rm --name "$temp" --network none --memory 1g \
  -e MYSQL_ALLOW_EMPTY_PASSWORD=yes -e MYSQL_DATABASE=hanchi mysql:8.4 \
  --skip-log-bin --innodb-flush-log-at-trx-commit=0 --innodb-doublewrite=OFF --performance-schema=OFF \
  --server-id=99 --replica-parallel-workers=1 --relay-log=relay --relay-log-purge=OFF --skip-replica-start --replicate-do-db=hanchi > /dev/null

# 처음 켤 때 잠깐 뜨는 준비용 서버는 TCP를 받지 않으므로 127.0.0.1로 확인한다.
for _ in $(seq 120); do
  docker exec "$temp" mysqladmin ping -h 127.0.0.1 --silent > /dev/null 2>&1 && ready=1 && break
  sleep 1
done
[ -n "${ready:-}" ] || { echo "임시 MySQL이 켜지지 않았습니다." >&2; exit 1; }

read_backup "$file" | db "$temp" hanchi
echo "복구: $file ($((SECONDS - started))초)"

# 변경 기록을 준비한 곳까지 모두 실행할 때까지 기다린다.
wait_applied() {
  local status
  while true; do
    status=$(docker exec "$temp" mysql -uroot -e 'SHOW REPLICA STATUS\G')
    if ! grep -q 'Last_SQL_Errno: 0$' <<< "$status"; then
      grep 'Last_SQL_Error:' <<< "$status" >&2
      echo "변경 기록을 실행하지 못했습니다." >&2
      return 1
    fi
    if grep -Eq 'Replica_SQL_Running: No|Replica_SQL_Running_State: Replica has read all relay log' <<< "$status"; then
      return
    fi
    sleep 1
  done
}

# MySQL 이미지에 mysqlbinlog가 없어, 변경 기록을 복제 서버가 받은 것처럼 놓고 MySQL이 직접 이어서 실행하게 한다.
apply_binlogs() {
  local server binlog first until_file until_position names number name
  server=$(backup_field "$file" hanchi-server)
  binlog=$(backup_field "$file" hanchi-binlog)
  if [ -z "$server" ] || [ -z "$binlog" ]; then
    echo "변경 기록을 이어 붙일 수 없는 예전 백업입니다. --to-latest 없이 실행하세요." >&2
    return 1
  fi
  read -r first until_file until_position <<< "$binlog"

  names=$(offsite_list "offsite:binlog/$server" | sed 's/\.gz$//' | awk -v first="$first" '$0 >= first')
  # 백업하는 동안의 기록까지 다 있어야 이어 붙일 수 있다. 없으면 백업 그대로가 최신이다.
  if [ -z "$names" ] || [[ "$(tail -n 1 <<< "$names")" < "$until_file" ]]; then
    echo "변경 기록: 백업 뒤에 올라온 것이 없습니다."
    return
  fi
  # 하나라도 빠지면 그 뒤를 실행해도 틀린 DB가 된다.
  number=$((10#${first##*.}))
  for name in $names; do
    if [ "$name" != "$(printf '%s.%06d' "${first%.*}" "$number")" ]; then
      echo "변경 기록 $(printf '%s.%06d' "${first%.*}" "$number")이 없습니다." >&2
      return 1
    fi
    number=$((number + 1))
  done

  offsite copy --transfers 8 --files-from <(sed 's/$/.gz/' <<< "$names") "offsite:binlog/$server" "$logs"
  gzip -d "$logs"/*.gz
  sed 's|^|./|' <<< "$names" > "$logs/relay.index"
  docker cp -q "$logs/." "$temp:/var/lib/mysql/"
  docker exec -u root "$temp" sh -c 'cd /var/lib/mysql && chown mysql:mysql . binlog.* relay.index'

  # 백업하는 동안의 거래는 백업에 이미 들어 있을 수 있다. 행 전체를 덮어쓰는 IDEMPOTENT로 실행하면 두 번 해도 결과가 같다.
  db "$temp" <<SQL
CHANGE REPLICATION SOURCE TO SOURCE_HOST='none', RELAY_LOG_FILE='$first', RELAY_LOG_POS=4;
SET GLOBAL replica_exec_mode = 'IDEMPOTENT';
START REPLICA SQL_THREAD UNTIL RELAY_LOG_FILE='$until_file', RELAY_LOG_POS=$until_position;
SQL
  wait_applied
  # 그 뒤로는 행이 하나라도 어긋나면 멈춘다.
  db "$temp" <<SQL
STOP REPLICA;
SET GLOBAL replica_exec_mode = 'STRICT';
START REPLICA SQL_THREAD;
SQL
  wait_applied
  db "$temp" <<< 'STOP REPLICA'
  echo "변경 기록: $(wc -l <<< "$names")개를 이어서 되살림 ($((SECONDS - started))초)"
}
[ -z "$to_latest" ] || apply_binlogs

# 빈 DB도 돈은 맞으므로, 백업할 때 적어 둔 건수가 모두 들어왔는지부터 본다.
expect=${expect:-$(backup_field "$file" hanchi-backup)}
[ -n "$expect" ] || { echo "backup.sh로 만든 백업이 아닙니다." >&2; exit 1; }
for item in $expect; do
  table=${item%%=*}
  expected=${item#*=}
  actual=$(db "$temp" hanchi <<< "SELECT COUNT(*) FROM $table")
  echo "건수: $table $actual (백업 직전 $expected)"
  [ "$actual" -ge "$expected" ] || { echo "복구한 $table 건수가 모자랍니다." >&2; exit 1; }
done

result=$(db "$temp" hanchi < ../loadtest/verify.sql)
echo "$result"
if ! awk -F'\t' 'NF == 2 { checks++; if ($2 != 0) broken = 1 } END { exit !(checks && !broken) }' <<< "$result"; then
  echo "복구한 DB의 돈이 맞지 않습니다." >&2
  exit 1
fi
echo "마지막 거래: $(db "$temp" hanchi <<< 'SELECT COALESCE(MAX(created_at), "없음") FROM ledger_transaction')"
echo "복구 확인 완료: 돈이 모두 맞습니다."

if [ -n "$save" ]; then
  dump "$temp" "$save"
  echo "되살린 DB를 저장함: $save"
fi
