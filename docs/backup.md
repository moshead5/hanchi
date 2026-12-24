# DB 백업과 복구

매일 새벽 4시에 운영 DB를 백업하고, 그 백업을 실제로 복구해 돈이 맞는지 확인한다.

```
운영 MySQL ─▶ 백업 파일 ─▶ 암호화해서 R2에 올림 ─▶ 다시 받아 임시 MySQL에 복구 ─▶ 건수와 돈 확인
 (읽기만)     (14일 보관)      (90일 보관)              (네트워크 없음, 끝나면 삭제)
```

- 백업하는 동안에도 송금은 멈추지 않는다.
- 복구 확인은 매번 새 임시 DB에서 하므로 운영 DB를 덮어쓰지 않는다.
- **마지막 백업 뒤의 거래는 되살릴 수 없다.** 최대 하루치다. 더 줄이려면 `backup/install-timer.sh`의 `OnCalendar`를 `hourly`로 바꾸고 다시 실행한다.
- 백업에는 회원 이메일과 비밀번호 해시가 들어 있다. 다른 사람에게 보내거나 저장소에 올리지 않는다.

## 켜기

미니PC에서 실행한다. 저장소는 `~/server/hanchi`에 있다고 본다. 백업은 그 옆의 `~/server/hanchi-backup`에 저장된다.

**1. 한 번 실행해 보기.** 마지막 줄에 "복구 확인 완료: 돈이 모두 맞습니다."가 나오면 된다.

```bash
cd ~/server/hanchi && git pull
./backup/backup.sh
```

**2. 다른 곳에 올리기.** 같은 디스크에만 두면 디스크가 고장 날 때 백업도 함께 사라진다. Cloudflare R2는 매달 10GB까지 무료다. 결제 수단을 등록하라고 할 수 있다.

1. Cloudflare 대시보드의 R2에서 버킷을 만든다(예: `hanchi-backup`). 공개로 바꾸지 않는다.
2. R2 API 토큰을 만든다. 권한은 **개체 읽기 및 쓰기(Object Read & Write)**, 대상은 이 버킷만 고른다.
3. 화면에 나온 S3 API 주소와 키 두 개를 아래 명령이 물을 때 넣는다.

```bash
sudo apt install rclone
./backup/offsite-setup.sh
./backup/backup.sh
```

연결되면 **백업 암호가 한 번 나온다. 비밀번호 관리 앱에 저장한다.** 미니PC가 고장 났을 때 이 암호가 없으면 백업을 열 수 없다.

**3. 매일 실행하기**

```bash
./backup/install-timer.sh
docker compose -f monitoring/compose.yaml up -d      # 모니터링 화면에 "마지막 백업"이 나온다
```

실패하면 그날의 기록이 남지 않아, 26시간이 지나면 모니터링 화면의 "마지막 백업"이 빨간색이 된다. 이유는 `journalctl -u hanchi-backup -n 50`에 있다.

## 복구 연습

운영 DB는 건드리지 않는다.

```bash
./backup/restore-check.sh                                      # 이 서버의 최신 백업
rclone --config backup/rclone.conf lsf offsite:                # 올려 둔 백업 목록
./backup/restore-check.sh offsite:hanchi-20261224-040000.sql.gz
```

## 실제로 복구하기

**운영 DB를 지우고 백업으로 바꾸는 작업이다.** 백업한 뒤의 거래는 사라진다.

디스크를 바꿨거나 새 서버라면 먼저 준비한다. `hanchi`와 `hanchi-deploy`를 나란히 두고 `.env`와 `.env.demo`를 새로 만든다. DB 비밀번호와 `JWT_SECRET`은 예전과 달라도 된다. `./backup/offsite-setup.sh`를 실행하고 저장해 둔 백업 암호를 넣은 뒤 백업을 내려받는다.

```bash
cd ~/server/hanchi
rclone --config backup/rclone.conf copy offsite:hanchi-20261224-040000.sql.gz ../hanchi-backup
```

**1. 앱을 멈추고, 쓸 백업을 확인한다.** DB가 아직 켜진다면 지금 상태도 `./backup/backup.sh`로 저장해 둔다. 마지막 확인에서 실패해도 파일은 남는다.

```bash
FILE=~/server/hanchi-backup/hanchi-20261224-040000.sql.gz
cd ~/server/hanchi-deploy
docker compose stop app
docker compose up -d --wait mysql
../hanchi/backup/restore-check.sh "$FILE"
```

**2. 운영 DB를 비우고 백업을 넣는다.** 로그인 토큰은 지운다. 백업한 뒤에 로그아웃한 토큰이 다시 살아나기 때문이다. 회원은 다시 로그인하면 된다.

```bash
docker exec hanchi-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -e "DROP DATABASE hanchi; CREATE DATABASE hanchi"'
gunzip -c "$FILE" | docker exec -i hanchi-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot hanchi'
docker exec hanchi-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot hanchi -e "DELETE FROM refresh_token"'
```

**3. 돈을 확인하고 앱을 켠다.** 숫자가 모두 0이어야 한다(마지막 줄은 송금 건수다).

```bash
docker exec -i hanchi-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -N --default-character-set=utf8mb4 hanchi' < ../hanchi/loadtest/verify.sql
docker compose up -d
```

새 서버라면 [모니터링](monitoring.md)의 `setup.sh`도 다시 실행한다. 밀린 정산은 앱이 켜지면 알아서 한다.
