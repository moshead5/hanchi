# 운영 서버 모니터링

운영 중인 한치의 상태를 Grafana 화면 하나로 본다. 앱과 MySQL이 켜져 있는지, 오류와 거절이 있었는지, 응답이 느려졌는지, 장비가 버티는지를 보여 준다.

```
내 PC ─ SSH 터널 ─▶ Grafana ─▶ Prometheus ─┬▶ 한치 앱(관리 포트 9090)
                                           ├▶ MySQL 상태
                                           └▶ 미니PC 전체(CPU, 메모리, 디스크)
```

- 운영 서비스와 따로 켜고 끈다. 모니터링이 멈춰도 송금에는 영향이 없다.
- Grafana만 서버 자신(`127.0.0.1:8120`)에 열린다. 로그인 없이 보기만 할 수 있으니 **Cloudflare 터널에 연결하지 않는다.**
- 기록은 30일 동안, 최대 약 5GB까지 남는다.

## 켜기

미니PC에서 실행한다. 운영 배포 파일은 `hanchi-deploy`, 저장소는 `hanchi` 폴더에 나란히 있다고 본다.

**1. 앱의 측정값 켜기.** 최신 코드를 받고 배포 파일의 `app` 환경 변수에 `MANAGEMENT_PORT: "9090"`을 넣는다. `ports`에는 추가하지 않는다. 앱이 다시 켜지는 동안 잠깐 접속이 안 된다.

```bash
cd ~/server/hanchi && git pull
cd ~/server/hanchi-deploy
cp docker-compose.yml docker-compose.yml.bak
sed -i '/SERVER_PORT: "8080"/a\      MANAGEMENT_PORT: "9090"' docker-compose.yml   # 한 번만 실행한다
docker compose up -d --build app
```

**2. 모니터링 켜기.** `setup.sh`는 MySQL에 상태만 읽는 계정을 만든다. 송금과 회원 데이터는 읽을 수 없다. 비밀번호는 무작위로 만들어 `monitoring/.env`에만 저장하고 화면에 보여 주지 않는다.

```bash
cd ~/server/hanchi
./monitoring/setup.sh
docker compose -f monitoring/compose.yaml up -d
```

**3. 확인.** 1분 뒤에 실행해 세 줄이 모두 `1`이면 된다.

```bash
docker compose -f monitoring/compose.yaml exec prometheus promtool query instant http://localhost:9090 up
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8111/actuator/prometheus   # 401이어야 한다
```

## 보기

내 PC에서 아래를 켜 두고 http://localhost:8120 을 연다.

```powershell
ssh -L 8120:localhost:8120 사용자이름@미니PC주소
```

| 보이는 것 | 할 일 |
| --- | --- |
| 앱 서버나 MySQL이 "꺼짐" | `docker ps`와 `docker logs hanchi-app`을 본다. MySQL만 꺼져도 화면은 열리지만 요청은 실패한다 |
| 하루 오류가 1 이상 | 앱 로그에서 `ERROR`를 찾는다 |
| 하루 거절이 늘어남 | "DB 연결"의 대기와 "행 잠금 대기"를 함께 본다 |
| 요청과 응답 시간이 "접속 없음" | 고른 기간에 들어온 요청이 없거나 너무 적은 것이다. 오류가 아니다. 앱을 다시 켠 뒤 API마다 첫 요청은 그래프에 나오지 않는다 |
| 디스크 쓰기 1번이 계속 4ms 이상 | 부하 테스트에서 송금이 밀렸던 상태다. [부하 테스트](performance/load-test.md) 참고 |
| 마지막 백업이 26시간을 넘음 | `journalctl -u hanchi-backup -n 50`으로 실패한 이유를 본다. "기록 없음"은 아직 한 번도 성공하지 않은 것이다. [백업과 복구](backup.md) 참고 |
| 기록 전송이 15분을 넘음 | 거래 기록이 밖으로 나가지 않고 있다. 지금 디스크가 고장 나면 이 시간만큼의 거래를 잃는다. `journalctl -u hanchi-binlog -n 50`을 본다. "사용 안 함"은 R2를 연결하지 않아 보낸 적이 없는 것이다 |
| 디스크 사용량 85% 이상 | 오래된 도커 이미지와 로그를 정리한다 |

## 관리자 화면에서 보기

관리자로 로그인해 "서버 상태"를 열면 SSH 없이 요약을 볼 수 있다. 앱과 DB가 정상인지, 1분당 요청, 응답 시간, 오류 수, 디스크 사용량과 함께 요청, 응답 시간, CPU, 메모리의 그래프가 최근 1시간부터 7일까지 나온다. API별 응답 시간, DB 연결, 디스크 쓰기 시간은 Grafana에서 본다. 앱이 Prometheus에서 값을 읽어 관리자에게만 주므로 Grafana와 Prometheus는 지금처럼 밖에 열지 않는다.

배포 파일의 `app` 환경 변수에 `PROMETHEUS_URL`을 넣어야 값이 모두 나온다. 넣지 않으면 앱과 DB의 상태만 나온다. `up -d` 때 앱이 다시 켜지는 동안 잠깐 접속이 안 된다.

```bash
cd ~/server/hanchi && git pull
cd ~/server/hanchi-deploy
cp docker-compose.yml docker-compose.yml.bak
sed -i '/MANAGEMENT_PORT: "9090"/a\      PROMETHEUS_URL: "http://prometheus:9090"' docker-compose.yml   # 한 번만 실행한다
docker compose up -d --build
```

앱이 꺼지면 이 화면도 열리지 않는다. 장애 원인은 Grafana에서 찾는다.

## 알림을 붙일 때

알림은 아직 없다. 붙일 때 알아 둘 점은 다음과 같다.

- **Grafana 화면에서는 알림을 만들 수 없다.** 보기 전용이고, 다시 켜면 초기화된다. `monitoring/grafana/provisioning/alerting/`에 파일로 넣어야 남는다.
- 디스코드 웹훅 주소는 비밀 값이다. 저장소가 공개되어 있으므로 파일에 직접 쓰지 말고 `monitoring/.env`에 넣고, `compose.yaml`에서 Grafana의 환경 변수로 넘긴다.
- 미니PC가 꺼지면 알림도 함께 멈춘다. 이것까지 알려면 밖에서 사이트를 확인하는 서비스가 따로 필요하다.

| 알릴 때 | 식 |
| --- | --- |
| 앱이 1분 넘게 꺼짐 | `up{job="hanchi"} == 0` |
| MySQL이 1분 넘게 꺼짐 | `mysql_up == 0 or up{job="mysql"} == 0` |
| 서버 오류가 남 | `hanchi-ops.json`의 "하루 오류" 식에서 `24h`를 `10m`으로 바꾼 값이 0보다 큼 |
| 백업이 26시간 넘게 성공하지 않음 | `time() - hanchi_backup_last_success_timestamp_seconds > 93600` |
| 거래 기록이 15분 넘게 나가지 않음 | `time() - hanchi_binlog_safe_until_timestamp_seconds > 900` |
| 디스크 사용량 85% 이상 | `1 - node_filesystem_avail_bytes{mountpoint="/"} / node_filesystem_size_bytes{mountpoint="/"} >= 0.85` |

## 끄기

```bash
docker compose -f monitoring/compose.yaml down      # 기록까지 지우려면 -v를 붙인다
```

운영 서비스를 `docker compose down`으로 내릴 때는 모니터링을 먼저 끈다. 켜져 있으면 네트워크를 쓰는 중이라는 오류가 나온다. 서비스는 정상으로 내려간다.
