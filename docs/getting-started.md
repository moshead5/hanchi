# 실행 가이드

## 백엔드

Docker와 JDK 21이 필요하다.

```bash
cp .env.example .env      # 비밀번호, JWT_SECRET, 첫 관리자 계정을 채운다
docker compose up -d --wait
./gradlew bootRun
```

- Swagger UI: http://localhost:8080/swagger-ui.html
  (`API_DOCS_PUBLIC=true`일 때만 열린다. 기본은 관리자만 `/v3/api-docs`를 읽을 수 있다)
- 상태 확인: http://localhost:8080/actuator/health

프록시나 터널 뒤에서 공개할 때는 `.env`의 `CLIENT_IP_HEADER`에 접속자 IP가 담긴 헤더 이름을 넣는다. Cloudflare는 `CF-Connecting-IP`다.
비워 두면 모든 접속자를 한 명으로 세어 로그인 횟수 제한에 함께 걸린다.

## 화면

Node.js 22가 필요하다. 백엔드를 먼저 켠 뒤 실행한다.

```bash
cd frontend
npm ci
npm run dev      # http://localhost:5173
```

- 회원: 로그인·회원가입, 계좌 홈(충전, 1일 한도 변경), 송금(지금, 나중에 한 번, 매달 자동으로), 예약, 거래 내역, 알림, 마이페이지(이름·비밀번호 변경)
- 관리자: 회원 관리(잠금, 계좌 동결, 거래 조회, 송금 취소), 정산, 동시 송금, 관리 기록, 서버 상태, API 문서와 실행. `.env`의 `ADMIN_EMAIL` 계정으로 로그인하면 열린다
- `/api`와 `/v3` 요청은 개발 서버가 백엔드로 넘긴다. 주소가 다르면 `BACKEND_URL`로 바꾼다

## 테스트 데이터

`.env`의 `DEMO_PASSWORD`를 채우고 켜면 테스트 회원 12명(`demo01@example.com`~`demo12@example.com`)과 지난 60일의 충전·송금 약 330건을 한 번만 만든다.
비밀번호는 모두 `DEMO_PASSWORD`이고, 거래는 `demo01`이 가장 많다. 실제 서비스 코드로 만들어 원장과 잔액이 맞는다.
`DEMO_PASSWORD`를 계속 넣어 두면 관리자의 API 문서 화면이 테스트 회원 로그인 칸을 미리 채운다. 이 값은 관리자에게만 준다.

로그인 화면의 "체험 계정으로 둘러보기"도 이 테스트 회원을 쓴다. `DEMO_PASSWORD`가 없거나 로그인할 수 있는 테스트 회원이 없으면 체험을 시작할 수 없다는 안내가 나온다.
체험은 1시간 뒤에 끝난다. 회원 체험은 조회, 충전, 송금만, 관리자 체험은 조회만 된다. 체험에 새 기능을 열려면 `SecurityConfig`의 허용 목록에 적는다.

원장은 지울 수 없으므로 되돌리려면 DB를 백업에서 복구해야 한다.

## 일 마감 정산

매일 00:30에 전날을 정산한다. 밀린 날이 있으면 오래된 날부터 차례로 하고, 서버가 죽으면 멈춘 곳부터 이어서 한다.
DB가 죽었을 때는 마지막 커밋의 결과를 알 수 없어 그날을 처음부터 다시 정산한다.
돈이 맞지 않으면 `MISMATCH`로 멈추고, 관리자가 원인을 확인해 다시 실행할 때까지 다음 날로 넘어가지 않는다.
서버 한 대에서만 켜는 것을 전제로 한다.

## 예약 송금과 자동이체

서버가 10초마다 보낼 때가 된 예약을 찾아 보낸다. 서버가 꺼져 시각을 놓쳤으면 켜지는 대로 보낸다.
하루(24시간)를 넘겼으면 보내지 않고 실패로 끝내며, 회원에게 알린다. 그 사이 회원이 직접 보냈을 수 있기 때문이다.

- 매달 보내는 날이 없는 달에는 말일에 보낸다. 31일이면 2월에는 28일이나 29일, 3월에는 다시 31일이다.
- 잔액이나 1일 한도가 모자라면 그날 자정 전까지 매시 정각에 다시 시도한다. 그래도 안 되면 실패로 끝낸다.
- 보내는 계좌나 받는 계좌가 정지됐거나 회원이 잠겼으면 바로 실패로 끝낸다.
- 자동이체는 이번 달에 실패해도 다음 달에 다시 보낸다.

간격은 `application.yml`의 `hanchi.scheduled-transfer.check-interval`로 바꾼다.

## 테스트

```bash
./gradlew test            # Testcontainers가 MySQL을 직접 띄우므로 Docker만 켜져 있으면 된다
cd frontend && npm test   # 화면
```

오래 걸리는 측정은 따로 실행한다.

```bash
./gradlew loadTest        # 송금 10,000건 동시 실행
./gradlew crashTest       # 송금, 예약 송금, 정산 도중에 서버와 MySQL을 강제 종료하고 돈이 맞는지 확인
./gradlew lockBenchmark   # 락 전략 3가지 비교. docs/performance/lock-strategy.md 참고
```

실제 서버에 초당 송금을 보내 처리량과 응답 시간을 재는 방법은 [부하 테스트](performance/load-test.md)에 있다.
