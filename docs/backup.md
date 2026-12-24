# DB 백업과 복구

매일 새벽 4시에 운영 DB를 통째로 백업하고, 임시 DB에 복구해 돈이 맞는지 확인한다. R2를 연결하면 백업을 밖에도 두고, 그 뒤에 바뀐 내용(변경 기록)을 5분마다 보낸다.

> **지금 운영 상태(2026-12-25 확인):** 매일 백업과 복구 확인만 쓴다. R2는 연결하지 않아 백업이 미니PC의 디스크에만 있다. 실수로 데이터를 지웠거나 DB가 망가졌을 때는 마지막 백업으로 되돌릴 수 있지만(그 뒤 최대 하루치 거래는 잃는다), **디스크가 고장 나면 백업까지 모두 잃는다.**

```
매일   운영 MySQL ─▶ 백업 파일 ─▶ (R2를 연결하면 암호화해서 올림) ─▶ 임시 MySQL에 복구 ─▶ 건수와 돈 확인

R2를 연결했을 때만
5분마다 운영 MySQL ─▶ 변경 기록 ─▶ 암호화해서 R2에 올림 (하루 한 번, 앞 백업에 이어 붙여 확인)
```

- 백업하는 동안에도 송금은 멈추지 않는다.
- 복구 확인은 매번 새 임시 DB에서 하므로 운영 DB를 덮어쓰지 않는다.
- 백업은 이 서버에 14일 둔다. R2를 연결하면 R2에 백업은 90일, 변경 기록은 14일 둔다.

| 디스크가 고장 났을 때 | 되살릴 수 있는 것 |
| --- | --- |
| R2를 연결하지 않음(지금 운영) | 없음. 백업도 같은 디스크에 있다 |
| R2를 연결함 | 마지막 전송까지. 보통 최대 5분 남짓의 거래를 잃고, 전송이 멈춰 있었다면 그만큼 더 잃는다 |

- 백업에는 회원 이메일과 비밀번호 해시가 들어 있다. 다른 사람에게 보내거나 저장소에 올리지 않는다.

## 켜기

미니PC에서 실행한다. 저장소는 `~/server/hanchi`에 있다고 본다. 백업은 그 옆의 `~/server/hanchi-backup`에 저장된다.

**1. 한 번 실행해 보기.** 마지막 줄에 "복구 확인 완료: 돈이 모두 맞습니다."가 나오면 된다.

```bash
cd ~/server/hanchi && git pull
./backup/backup.sh
```

**2. 다른 곳에 올리기(선택, 지금 운영에서는 쓰지 않음).** 같은 디스크에만 두면 디스크가 고장 날 때 백업도 함께 사라진다. Cloudflare R2는 매달 10GB까지 무료다. 결제 수단을 등록하라고 할 수 있다.

1. Cloudflare 대시보드의 R2에서 버킷을 만든다(예: `hanchi-backup`). 공개로 바꾸지 않는다.
2. R2 API 토큰을 만든다. 권한은 **개체 읽기 및 쓰기(Object Read & Write)**, 대상은 이 버킷만 고른다.
3. 화면에 나온 S3 API 주소와 키 두 개를 아래 명령이 물을 때 넣는다.

```bash
sudo apt install rclone
./backup/offsite-setup.sh
./backup/backup.sh
```

연결되면 **백업 암호가 한 번 나온다. 비밀번호 관리 앱에 저장한다.** 미니PC가 고장 났을 때 이 암호가 없으면 백업을 열 수 없다.

**3. 자동으로 실행하기.** 매일 백업을 등록한다. R2를 연결했으면 5분마다의 전송도 함께 등록한다.

```bash
./backup/install-timer.sh
docker compose -f monitoring/compose.yaml up -d
```

모니터링 화면에서 "마지막 백업"이 26시간, "기록 전송"이 15분을 넘으면 빨간색이 된다. 이유는 `journalctl -u hanchi-backup -n 50`과 `journalctl -u hanchi-binlog -n 50`에 있다. R2를 연결하지 않으면 "기록 전송"은 "사용 안 함"으로 나온다.

### R2에 매일 백업만 올리고 있었다면

R2 연결과 백업 암호는 그대로 쓴다. 이미 만든 백업도 계속 복구할 수 있다. 다만 변경 기록 전송을 넣기 전의 백업에는 변경 기록을 이어 붙일 수 없으므로 **새 백업을 한 번 만들어야** 그때부터 5분 단위로 지켜진다.

```bash
cd ~/server/hanchi && git pull
./backup/backup.sh
./backup/install-timer.sh
```

## 복구 연습

운영 DB는 건드리지 않는다.

```bash
./backup/restore-check.sh                                      # 이 서버의 최신 백업

# R2를 연결했을 때
./backup/restore-check.sh --to-latest                          # R2의 최신 백업 + 변경 기록
rclone --config backup/rclone.conf lsf offsite:                # 올려 둔 백업 목록
./backup/restore-check.sh offsite:hanchi-20261224-040000.sql.gz
```

## 실제로 복구하기

**운영 DB를 지우고 백업으로 바꾸는 작업이다.** 되살릴 DB를 임시 MySQL에서 먼저 만들어 돈을 확인하고, 맞을 때만 운영에 넣는다.

디스크를 바꿨거나 새 서버라면 먼저 준비한다. R2를 연결해 두었을 때만 되살릴 수 있다. `hanchi`와 `hanchi-deploy`를 나란히 두고 `.env`와 `.env.demo`를 새로 만든다. DB 비밀번호와 `JWT_SECRET`은 예전과 달라도 된다. `./backup/offsite-setup.sh`를 실행하고 저장해 둔 백업 암호를 넣는다.

**1. 앱과 전송을 멈추고, 되살릴 DB를 만든다.** 마지막에 "돈이 모두 맞습니다"와 "되살린 DB를 저장함"이 나와야 한다. "마지막 거래"가 어디까지 되살아났는지 보여 준다.

```bash
sudo systemctl stop hanchi-binlog.timer hanchi-backup.timer      # 새 서버라면 아직 없으므로 건너뛴다
cd ~/server/hanchi-deploy
docker compose stop app
docker compose up -d --wait mysql
FILE=~/server/recovered.sql.gz
../hanchi/backup/restore-check.sh --to-latest --save "$FILE"
```

- **R2를 연결하지 않았으면 `--to-latest`를 뺀다.** 이 서버의 최신 백업을 쓰고, 그 뒤의 거래는 되살리지 못한다.
- R2의 최신 백업이 열리지 않으면 `--save "$FILE"` 뒤에 `offsite:파일이름`을 붙여 그 전 백업을 쓴다. 변경 기록은 14일치가 있다.
- DB가 아직 켜지고 데이터가 잘못된 것이 문제라면, `--to-latest`는 잘못된 변경까지 되살린다. 이때는 `--to-latest`를 빼고 문제가 생기기 전의 백업을 고른다.

**2. 운영 DB를 비우고 백업을 넣는다.** 로그인 토큰은 지운다. 마지막 전송 뒤에 로그아웃한 토큰이 다시 살아나기 때문이다. 회원은 다시 로그인하면 된다.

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

**4. 바로 새 백업을 만든다.** 새 서버의 변경 기록은 새 백업에만 이어 붙일 수 있다. 확인이 끝나면 `recovered.sql.gz`는 지운다.

```bash
cd ~/server/hanchi
./backup/backup.sh
./backup/install-timer.sh
```

새 서버라면 [모니터링](monitoring.md)의 `setup.sh`도 다시 실행한다. 밀린 정산은 앱이 켜지면 알아서 한다.
