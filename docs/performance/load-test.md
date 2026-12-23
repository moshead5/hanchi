# 부하 테스트

송금 API가 초당 몇 건까지 버티는지, 응답이 얼마나 걸리는지 잰다.

**목표:** 초당 송금 100건에서 95%가 0.3초 안에 끝나고, 실패가 없고, 끝난 뒤 돈이 1원도 틀리지 않는다.

```
Windows PC (k6) ── 내부망 ──▶ 미니PC: 앱 서버 ─▶ MySQL
                                       └────────┴─▶ Prometheus ─▶ Grafana
```

운영과 분리된 앱 서버와 MySQL을 미니PC에 따로 띄운다. 운영 DB에 부하를 주면 테스트 거래가 원장에 영원히 남고, 공개 주소로 보내면 서버가 아니라 Cloudflare를 재게 된다. 그래서 스크립트는 내부망 주소만 받는다.

## 1. 미니PC에서 켜기

`lockBenchmark`가 끝난 뒤에 시작한다. 저장소를 받은 폴더에서 실행한다. Docker만 있으면 되고 Java는 설치하지 않아도 된다.

```bash
git pull
docker run --rm -u "$(id -u):$(id -g)" -e GRADLE_USER_HOME=/work/.gradle/home \
  -v "$PWD":/work -w /work eclipse-temurin:21-jdk ./gradlew bootJar --no-daemon
ls -l build/libs/hanchi-0.0.1-SNAPSHOT.jar   # 약 70MB 파일이어야 한다
docker compose -f loadtest/compose.yaml up -d
hostname -I        # 첫 번째 주소가 미니PC의 내부망 주소다
```

- JDK 21이 설치된 장비에서는 `docker run` 대신 `./gradlew bootJar`만 실행해도 된다.
- 권한 오류(`Permission denied`)가 나면 전에 root로 빌드한 파일이 남은 것이다. `sudo chown -R "$(id -u):$(id -g)" build .gradle`로 주인을 바꾸고 다시 만든다.
- `bind source path does not exist` 오류가 나면 jar를 아직 만들지 않은 것이다.
- `build/libs/hanchi-0.0.1-SNAPSHOT.jar`가 파일이 아니라 폴더라면, 예전 설정으로 jar 없이 켜서 도커가 만든 빈 폴더다. `sudo rmdir`로 지우고 다시 만든다.
- 포트가 겹치면 앞에 `LOADTEST_PORT=28080 GRAFANA_PORT=23000`을 붙여 다시 켠다.
- 부하 테스트용 앱은 내부망에 18080 포트로 열린다. Docker가 연 포트는 `ufw`로 막히지 않으니, 공유기에서 이 포트를 외부로 넘기지 말고 측정이 끝나면 끈다.

## 2. Windows에서 준비하기

PowerShell에서 k6를 설치하고, 새 창을 연다. 저장소도 최신으로 받는다.

```powershell
winget install k6 --source winget
```

Grafana는 로그인이 없어서 미니PC 자신에게만 열려 있다. 다른 창에서 아래를 켜 두고 http://localhost:13000 을 연다.

```powershell
ssh -L 13000:localhost:13000 사용자이름@미니PC주소
```

## 3. 측정하기

프로젝트 폴더의 PowerShell에서 실행한다. PC는 유선으로 연결하는 것이 좋다. Wi-Fi 지연이 응답 시간에 그대로 더해진다.

```powershell
# 먼저 연결만 확인한다 (1분 남짓)
k6 run -e BASE_URL=http://미니PC주소:18080 -e SECONDS=10 -e ACCOUNTS=50 loadtest/transfer.js

# ① 목표 확인: 초당 100건, 5분
k6 run -e BASE_URL=http://미니PC주소:18080 -e REPORT=target.md loadtest/transfer.js

# ② 한계 찾기: 단계마다 1분씩 올린다
k6 run -e BASE_URL=http://미니PC주소:18080 -e "RATES=100,200,400,600,800" -e SECONDS=60 -e REPORT=limit.md loadtest/transfer.js

# ③ 최악의 경우: 모두가 한 계좌로 보낸다
k6 run -e BASE_URL=http://미니PC주소:18080 -e "RATES=50,100,200" -e SECONDS=60 -e TARGET=hot -e REPORT=hot.md loadtest/transfer.js
```

끝나면 결과표가 화면과 `REPORT`에 적은 파일에 남는다. 목표에 못 미치면 k6가 빨간 오류로 끝나는데, 한계 찾기에서는 정상이다.

| 옵션 | 뜻 | 기본값 |
| --- | --- | ---: |
| `RATES` | 초당 요청 수. 쉼표로 나누면 차례로 올린다 | 100 |
| `SECONDS` | 단계마다 재는 시간(초) | 300 |
| `ACCOUNTS` | 새로 만들 계좌 수 | 1000 |
| `TARGET` | `hot`이면 모두 한 계좌로 보낸다 | 분산 |
| `REPORT` | 결과를 저장할 파일 | load-test-result.md |

## 4. 돈이 맞는지 확인하기

미니PC에서 측정 직후에 실행한다. **`문제`가 모두 0이어야 한다.**

```bash
docker compose -f loadtest/compose.yaml exec -T mysql \
  sh -c 'mysql --default-character-set=utf8mb4 -t -uroot -p"$MYSQL_ROOT_PASSWORD" hanchi' < loadtest/verify.sql
```

`저장된_송금`은 지금까지 돌린 측정의 예열과 본 측정을 합친 수다. 과부하로 응답을 못 받은 송금도 서버에서는 끝났을 수 있어, k6가 센 성공보다 많을 수 있다.

## 5. 끄고 지우기

```bash
docker compose -f loadtest/compose.yaml down -v
```

부하 테스트용 DB와 측정 기록만 지워진다. Grafana 화면은 지우기 전에 캡처한다.

## 결과 읽는 법

- **못 보냄:** 응답이 밀려 k6가 제때 보내지 못한 요청이다. 0이 아니면 그 속도는 감당하지 못한 것이다.
- **한계:** 처음으로 "미달"이 나온 단계의 바로 앞 단계다. 그 뒤 단계는 앞에서 밀린 요청의 영향을 받을 수 있다.
- **느린 곳 찾기:** Grafana에서 응답 시간이 튄 순간에 함께 튄 그래프를 본다.

| 함께 튄 그래프 | 의심할 곳 |
| --- | --- |
| DB 연결의 "대기" | DB 연결 수가 모자라거나 DB가 느리다. 앱을 `DB_POOL_SIZE=20`으로 다시 켜서 비교한다 |
| 행 잠금 대기 | 같은 계좌에 송금이 몰린다 |
| CPU가 100% 가까이 | 장비의 한계다. 앱과 MySQL 가운데 누가 쓰는지 본다 |
| 디스크 기록이 더 늘지 않음 | 커밋할 때 디스크에 쓰는 속도가 한계다 |

- 앞 요청이 늦어도 정해진 속도로 계속 보낸다. 앞 요청을 기다리는 `lockBenchmark`와 방식이 달라 숫자를 직접 비교하지 않는다.
- k6의 응답 시간에는 네트워크 시간이 들어가고, Grafana의 응답 시간에는 들어가지 않는다.
- 미니PC에서 도는 다른 서비스의 영향을 받는다. 부하를 주기 전 CPU 사용률을 함께 적는다.
- 거의 빈 DB에서 잰 값이다. 거래가 수백만 건 쌓이면 달라질 수 있다.

## 운영 서버의 측정값을 볼 때 주의할 점

`MANAGEMENT_PORT`를 비워 두면 측정값은 아무도 볼 수 없다. 운영에서 켜면 `/actuator/health`도 그 포트로 옮겨 가므로, 배포 설정의 상태 확인 주소를 함께 바꿔야 한다. 이 포트는 로그인 없이 열리니 인터넷과 Cloudflare 터널에 연결하지 않는다.

## 결과

측정 후 결과표와 Grafana 캡처를 붙인다. 측정 조건(CPU, 메모리, 연결 방식, 평소 CPU 사용률)도 함께 적는다.
