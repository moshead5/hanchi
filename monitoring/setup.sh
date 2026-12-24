#!/bin/sh
# MySQL에 상태를 읽기만 하는 계정을 만든다. 여러 번 실행해도 된다.
# 비밀번호는 무작위로 만들어 monitoring/.env에만 저장하고 화면에 보여 주지 않는다.
set -eu
cd "$(dirname "$0")"
umask 077

if [ ! -s .env ]; then
  echo "EXPORTER_PASSWORD=$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')" > .env
fi
password=$(sed -n 's/^EXPORTER_PASSWORD=//p' .env)
if [ -z "$password" ]; then
  echo "monitoring/.env에 EXPORTER_PASSWORD가 없습니다. 파일을 지우고 다시 실행하세요." >&2
  exit 1
fi

# 비밀번호가 실행 중인 명령 목록에 보이지 않게 표준 입력으로 넘긴다.
docker exec -i hanchi-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot' <<SQL
CREATE USER IF NOT EXISTS 'exporter'@'%' IDENTIFIED BY '$password' WITH MAX_USER_CONNECTIONS 3;
ALTER USER 'exporter'@'%' IDENTIFIED BY '$password';
GRANT PROCESS, REPLICATION CLIENT ON *.* TO 'exporter'@'%';
SQL
echo "준비가 끝났습니다. docker compose -f monitoring/compose.yaml up -d 로 켜세요."
