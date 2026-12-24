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
| 24시간 서버 오류가 1 이상 | 앱 로그에서 `ERROR`를 찾는다 |
| 24시간 거절(503)이 늘어남 | "DB 연결"의 대기와 "행 잠금 대기"를 함께 본다 |
| 디스크 쓰기 1번이 계속 4ms 이상 | 부하 테스트에서 송금이 밀렸던 상태다. [부하 테스트](performance/load-test.md) 참고 |
| 디스크 사용량 85% 이상 | 오래된 도커 이미지와 로그를 정리한다 |

알림은 아직 없다. 문제가 생겨도 화면을 열어야 알 수 있다.

## 끄기

```bash
docker compose -f monitoring/compose.yaml down      # 기록까지 지우려면 -v를 붙인다
```

운영 서비스를 `docker compose down`으로 내릴 때는 모니터링을 먼저 끈다. 켜져 있으면 네트워크를 쓰는 중이라는 오류가 나온다. 서비스는 정상으로 내려간다.
