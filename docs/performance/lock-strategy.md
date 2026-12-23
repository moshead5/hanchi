# 락 전략 비교

송금할 때 두 계좌를 어떻게 보호할지, 세 가지 방식을 같은 부하로 비교한다.

| 전략 | 방법 |
| --- | --- |
| 비관적 락 | `SELECT ... FOR UPDATE`로 먼저 잠그고 읽는다. 지금 서비스가 쓰는 방식 |
| 낙관적 락 | 잠그지 않고 읽은 뒤, 저장할 때 `version`이 바뀌었으면 처음부터 다시 한다 |
| 조건부 UPDATE | `UPDATE ... WHERE balance >= ?` 한 번으로 검사와 차감을 함께 한다 |

## 실행 방법

Docker와 JDK 21이 필요하다. 프로젝트 폴더에서 실행하며, 기본 설정으로 7분쯤 걸린다. 측정용 MySQL을 따로 띄우므로 운영 DB는 건드리지 않는다.

```bash
# Ubuntu
./gradlew lockBenchmark
```

```powershell
# Windows. Docker Desktop을 먼저 켠다.
.\gradlew.bat lockBenchmark
```

아래부터는 Ubuntu 명령으로 적는다. Windows에서는 `./gradlew`를 `.\gradlew.bat`으로 바꾼다.

SSH 연결이 끊겨도 계속 돌게 하려면 `nohup`으로 실행한다.

```bash
nohup ./gradlew lockBenchmark > lock-benchmark.log 2>&1 &
tail -f lock-benchmark.log
```

결과표는 `build/lock-benchmark/날짜-시각.md`에 저장된다. 이 폴더는 저장소에 올라가지 않으니, 쓸 결과는 이 문서에 옮긴다.

조건을 바꿔 실행할 수 있다.

```bash
./gradlew lockBenchmark -Pconcurrency=64
./gradlew lockBenchmark -Paccounts=100 -Pretries=10
```

| 옵션 | 뜻 | 기본값 |
| --- | --- | ---: |
| `concurrency` | 동시에 송금하는 수 | 32 |
| `accounts` | 계좌 수. 적을수록 자주 부딪힌다 | 1000 |
| `warmup` | 측정 전에 미리 돌리는 시간(초) | 5 |
| `seconds` | 측정 시간(초) | 15 |
| `rounds` | 반복 횟수. 결과는 중앙값 | 3 |
| `retries` | 충돌했을 때 다시 시도하는 횟수 | 3 |

측정하는 동안 다른 프로그램과 서비스를 멈추고, 노트북이면 전원을 연결한다.

송금 10,000건 테스트는 따로 실행한다. 실제 서비스 코드를 쓴다.

```bash
./gradlew loadTest
```

## 측정 방법

- 세 전략은 락 방식만 다르다. 한도 합산, 거래 1건, 분개 2건은 같고 SQL 실행 횟수도 8번으로 같다.
- **분산**은 여러 계좌에 고르게, **집중**은 모두가 한 계좌로 보낸다.
- 라운드마다 전략의 실행 순서를 바꾼다. 측정마다 원장을 비우고, 끝나면 원장과 잔액을 대조한다.

## 결과를 볼 때 주의할 점

- 응답 시간은 **성공한 요청만** 잰 값이다. 실패가 많으면 응답 시간만 보고 빠르다고 판단하면 안 된다.
- 애플리케이션과 DB가 한 컴퓨터에서 CPU를 나눠 쓴다. 절대 수치보다 전략 사이의 차이를 본다.
- 앞 요청이 끝나야 다음 요청을 보내는 방식이다. 서버가 느려지면 들어오는 요청도 함께 줄어든다.
- JPA와 멱등키를 뺀 측정이라 실제 API의 처리량과는 다르다.
- 라운드마다 값이 크게 흔들리면 `seconds`와 `rounds`를 늘려 다시 잰다.

## 결과

2026.12.23 17:59, 미니PC에서 기본 옵션으로 측정했다. 값은 세 라운드의 중앙값이다.

| 조건 | 값 |
| --- | --- |
| CPU, 메모리 | AMD Ryzen 7 7730U(8코어 16스레드), 16GB |
| OS | Ubuntu Server 26.04.1 LTS(커널 7.0.0-56) |
| Java, MySQL | 21.0.13.1, 8.4.13(Docker, 기본 설정) |
| 옵션 | 동시 32, 계좌 1,000개, 예열 5초, 측정 15초, 3라운드, 재시도 3번 |

측정하는 동안 미니PC의 다른 서비스는 껐다.

### 분산: 여러 계좌에 고르게

| 전략 | 초당 성공 | 라운드별 최소~최대 | p50 ms | p95 ms | p99 ms | 재시도 | 실패 | 데드락 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 비관적 락 | 2,411 | 2,231~2,448 | 11.3 | 22.6 | 59.9 | 0 | 0 | 0 |
| 낙관적 락 | 2,200 | 2,179~2,214 | 10.4 | 45.4 | 74.5 | 2,887 | 2 | 0 |
| 조건부 UPDATE | 2,468 | 2,408~2,492 | 11.3 | 21.2 | 58.0 | 0 | 0 | 0 |

### 집중: 한 계좌로 몰림

| 전략 | 초당 성공 | 라운드별 최소~최대 | p50 ms | p95 ms | p99 ms | 재시도 | 실패 | 데드락 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 비관적 락 | 213 | 211~217 | 143.6 | 201.3 | 235.7 | 0 | 0 | 0 |
| 낙관적 락 | 211 | 207~218 | 19.7 | 108.6 | 140.3 | 14,846 | 3,865 | 0 |
| 조건부 UPDATE | 209 | 207~211 | 143.7 | 205.0 | 243.6 | 0 | 0 | 0 |

집중에서 낙관적 락은 요청의 54~55%가 재시도 3번을 다 쓰고 실패했다. 응답 시간이 짧아 보이는 것은 성공한 요청만 쟀기 때문이다.

모든 측정 뒤에 원장과 잔액을 대조했고 오차는 0원이었다.

<details>
<summary>라운드별 원본</summary>

```
round=1 SPREAD PESSIMISTIC tps= 2231.1 p50=   13.1ms p95=   22.6ms p99=   50.6ms ok=33515 retry=0 fail=0 deadlock=0
round=1 SPREAD OPTIMISTIC  tps= 2200.2 p50=   10.6ms p95=   45.4ms p99=   71.1ms ok=33127 retry=2807 fail=2 deadlock=0
round=1 SPREAD CONDITIONAL tps= 2467.9 p50=   11.3ms p95=   21.2ms p99=   58.0ms ok=37148 retry=0 fail=0 deadlock=0
round=1 HOT    PESSIMISTIC tps=  212.6 p50=  143.6ms p95=  200.8ms p99=  235.7ms ok=3219 retry=0 fail=0 deadlock=0
round=1 HOT    OPTIMISTIC  tps=  218.1 p50=   17.9ms p95=  108.4ms p99=  140.3ms ok=3293 retry=15029 fail=3880 deadlock=0
round=1 HOT    CONDITIONAL tps=  208.9 p50=  143.7ms p95=  208.0ms p99=  243.6ms ok=3164 retry=0 fail=0 deadlock=0
round=2 SPREAD CONDITIONAL tps= 2491.8 p50=   11.3ms p95=   20.2ms p99=   55.7ms ok=37399 retry=0 fail=0 deadlock=0
round=2 SPREAD PESSIMISTIC tps= 2448.3 p50=   11.3ms p95=   21.9ms p99=   59.9ms ok=36754 retry=0 fail=0 deadlock=0
round=2 SPREAD OPTIMISTIC  tps= 2178.8 p50=   10.4ms p95=   46.2ms p99=   76.7ms ok=32827 retry=2888 fail=2 deadlock=0
round=2 HOT    CONDITIONAL tps=  211.3 p50=  143.0ms p95=  201.5ms p99=  228.4ms ok=3200 retry=0 fail=0 deadlock=0
round=2 HOT    PESSIMISTIC tps=  217.4 p50=  142.2ms p95=  203.0ms p99=  227.8ms ok=3287 retry=0 fail=0 deadlock=0
round=2 HOT    OPTIMISTIC  tps=  206.9 p50=   19.7ms p95=  108.6ms p99=  137.3ms ok=3129 retry=14846 fail=3865 deadlock=0
round=3 SPREAD OPTIMISTIC  tps= 2213.8 p50=   10.4ms p95=   45.2ms p99=   74.5ms ok=33310 retry=2887 fail=4 deadlock=0
round=3 SPREAD CONDITIONAL tps= 2407.5 p50=   11.2ms p95=   22.6ms p99=   63.8ms ok=36141 retry=0 fail=0 deadlock=0
round=3 SPREAD PESSIMISTIC tps= 2411.4 p50=   11.3ms p95=   23.3ms p99=   61.4ms ok=36208 retry=0 fail=0 deadlock=0
round=3 HOT    OPTIMISTIC  tps=  211.5 p50=   20.3ms p95=  111.3ms p99=  142.3ms ok=3198 retry=14798 fail=3825 deadlock=0
round=3 HOT    CONDITIONAL tps=  207.3 p50=  144.8ms p95=  205.0ms p99=  244.7ms ok=3139 retry=0 fail=0 deadlock=0
round=3 HOT    PESSIMISTIC tps=  211.0 p50=  143.8ms p95=  201.3ms p99=  248.1ms ok=3194 retry=0 fail=0 deadlock=0
```

</details>

## 해석

**1. 분산과 집중에서 순위가 달라졌는가?**

분산에서는 낙관적 락만 조금 뒤처졌고(약 9% 느림), 집중에서는 세 방식의 초당 성공 건수가 거의 같아졌다. 모두가 한 계좌로 보내면 그 계좌의 잔액은 한 번에 한 명만 바꿀 수 있다. 어떤 방식을 써도 한 줄로 서야 하니 속도가 비슷해진다. 대신 실패에서 차이가 난다. 비관적 락과 조건부 UPDATE는 차례를 기다려 모두 성공했고, 낙관적 락은 요청의 절반 넘게 실패했다.

**2. 낙관적 락의 재시도와 실패는 어디서 생기는가? 재시도를 늘리면?**

잔액을 읽고 저장하는 사이에 다른 송금이 먼저 저장하면, 읽은 값이 옛것이 되어 처음부터 다시 해야 한다. 한 계좌로 몰리면 거의 매번 누군가 먼저 저장하므로 재시도가 쌓이고, 3번을 다 쓰면 실패한다.

재시도를 10번으로 늘리면 실패는 줄지만 더 오래 기다린다. 개발용 컨테이너(CPU 4개)에서 8초씩 한 번 돌려 확인했다. 미니PC와 다른 환경에서 짧게 잰 값이라 위의 표와 직접 비교하면 안 된다.

| 재시도 | 실패한 요청 | p95 ms |
| ---: | ---: | ---: |
| 3번 | 52% | 108 |
| 10번 | 12% | 274 |

**3. 비관적 락과 조건부 UPDATE의 차이는 라운드 사이의 흔들림보다 큰가?**

작다. 분산에서 두 방식의 차이는 약 2%인데, 비관적 락은 라운드마다 약 9%까지 달랐다. 집중에서도 차이(약 2%)가 라운드 사이의 차이(약 3%)보다 작다. 이 측정으로는 어느 쪽이 빠르다고 말할 수 없다.

**4. 조건부 UPDATE에서도 잔액을 다시 읽는 이유는?**

UPDATE는 잔액을 바꾸기만 하고, 바뀐 뒤 얼마인지는 알려주지 않는다. 원장에는 거래 후 잔액을 적어야 하므로 다시 읽는다. 원장에 거래 후 잔액을 남기지 않는다면 읽지 않아도 되고, 그러면 조건부 UPDATE가 더 빨라질 수 있다.

**5. 한도, 동결, 멱등키까지 생각하면 어떤 방식이 다루기 쉬운가?**

비관적 락이다. 계좌를 먼저 잠그면 그 뒤로는 아무도 값을 바꾸지 못한다. 이미 처리한 요청인지, 동결됐는지, 잔액과 한도가 충분한지를 차례로 확인하고 이유에 맞는 오류를 돌려줄 수 있다. 조건부 UPDATE는 돈을 먼저 빼고 나서 한도를 확인해야 하고, 실패했을 때 잔액 부족인지 동결인지 알려면 다시 조회해야 한다.

## 결론

비관적 락을 쓴다. 가장 빨라서가 아니라, 한 계좌로 몰려도 실패 없이 차례대로 처리하고 여러 조건을 잠근 상태에서 한 번에 확인할 수 있어서다. 조건부 UPDATE도 속도는 비슷했지만 확인할 조건이 많은 송금에서는 코드가 더 복잡해진다.

한계도 있다. 한 계좌로 몰리면 이 미니PC에서는 초당 약 210건이 최대였다. 이보다 많이 받아야 하는 계좌가 생기면 락 방식을 바꾸는 것으로는 부족하고, 입금을 모아서 처리하거나 잔액을 여러 줄로 나누는 설계가 필요하다.
