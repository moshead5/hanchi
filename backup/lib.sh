# 백업 스크립트가 함께 쓰는 설정과 함수. backup 폴더에서 source 한다.
# shellcheck shell=bash
umask 077

container=${DB_CONTAINER:-hanchi-mysql}
dir=${BACKUP_DIR:-$(cd ../.. && pwd)/hanchi-backup}

offsite() { rclone --config rclone.conf "$@"; }

# 다른 곳에 있는 폴더의 파일 이름을 순서대로. 폴더가 아직 없으면(3) 빈 목록이다.
offsite_list() {
  local code=0 names
  names=$(offsite lsf --files-only "$@" 2> /dev/null) || code=$?
  [ "$code" = 0 ] || [ "$code" = 3 ] || { echo "백업을 올린 곳에 접속하지 못했습니다(rclone 오류 $code)." >&2; return 1; }
  [ -z "$names" ] || sort <<< "$names"
}

# 컨테이너의 MySQL에 root로 접속한다. 비밀번호가 명령 목록에 보이지 않게 컨테이너 안의 환경 변수를 쓴다.
# 복구용 임시 MySQL은 비밀번호가 없다.
db() { docker exec -i "$1" sh -c 'MYSQL_PWD="${MYSQL_ROOT_PASSWORD:-}" exec mysql -uroot -N --default-character-set=utf8mb4 "$@"' sh "${@:2}"; }

# 모두 지워지지 않는 기록이라, 복구한 DB의 건수가 이보다 적으면 빠진 것이다.
count_rows() {
  db "$1" hanchi <<'SQL'
SELECT CONCAT('member=', (SELECT COUNT(*) FROM member),
              ' account=', (SELECT COUNT(*) FROM account),
              ' ledger_transaction=', (SELECT COUNT(*) FROM ledger_transaction),
              ' ledger_entry=', (SELECT COUNT(*) FROM ledger_entry));
SQL
}

# dump 컨테이너 저장할_파일 [with-binlog]
# 앞에는 백업 직전의 건수와 서버 번호, 뒤에는 이어 붙일 변경 기록의 위치를 적는다.
# --single-transaction: 송금을 막지 않고, 시작한 순간의 상태 그대로 읽는다.
#
# mysqldump의 --source-data는 정확한 위치를 적어 주지만 모든 쓰기를 잠깐 막는다. 잔액을 기다리는 송금과 서로 막혀
# 3초 동안 멈추므로 쓰지 않는다. 대신 읽기 전과 후의 위치를 적고, 그 사이는 겹쳐 실행해도 되는 방식으로 되살린다.
dump() {
  local from=$1 file=$2 binlog=${3:-} counts uuid first=''
  counts=$(count_rows "$from")
  uuid=$(db "$from" <<< 'SELECT @@server_uuid')
  if [ -n "$binlog" ]; then
    # 새 파일로 넘기면 앞 파일의 거래는 모두 커밋이 끝난 것이라 이 백업에 빠짐없이 들어 있다.
    first=$(db "$from" <<< 'FLUSH BINARY LOGS; SHOW BINARY LOG STATUS' | cut -f1)
  fi
  {
    echo "-- hanchi-backup $counts"
    echo "-- hanchi-server $uuid"
    docker exec "$from" sh -c 'MYSQL_PWD="${MYSQL_ROOT_PASSWORD:-}" exec mysqldump -uroot --single-transaction --quick \
      --routines --triggers --events --no-tablespaces --set-gtid-purged=OFF hanchi'
    if [ -n "$binlog" ]; then
      echo "-- hanchi-binlog $first $(db "$from" <<< 'SHOW BINARY LOG STATUS' | cut -f1,2 --output-delimiter=' ')"
    fi
  } | gzip > "$file"
  # 중간에 끊긴 파일에는 이 줄이 없다.
  if ! gzip -dc "$file" | tail -n 2 | grep -q '^-- Dump completed'; then
    echo "백업이 끝까지 저장되지 않았습니다." >&2
    return 1
  fi
}

# 백업 파일(이 서버의 경로 또는 offsite:이름)의 내용을 풀어서 내보낸다.
read_backup() {
  case $1 in
    offsite:*) offsite cat "$1" ;;
    *) cat "$1" ;;
  esac | gzip -dc
}

# backup_field 파일 이름: 백업에 적어 둔 값. 없으면 빈 값.
backup_field() { read_backup "$1" | sed -n "s/^-- $2 //p"; }

# write_metric 파일 이름 설명 시각: 모니터링이 읽을 파일에 적는다.
write_metric() {
  local file=../monitoring/textfile/$1.prom
  printf '# HELP %s %s\n# TYPE %s gauge\n%s %s\n' "$2" "$3" "$2" "$2" "$4" > "$file.tmp"
  chmod 644 "$file.tmp"
  mv "$file.tmp" "$file"
}
