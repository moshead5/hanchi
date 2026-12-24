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

- 회원: 로그인·회원가입, 계좌 홈(충전, 1일 한도 변경), 송금, 거래 내역, 알림, 마이페이지(이름·비밀번호 변경)
- 관리자: 회원 관리(잠금, 계좌 동결, 거래 조회, 송금 취소), 정산, 동시 송금, 관리 기록, 서버 상태, API 문서와 실행. `.env`의 `ADMIN_EMAIL` 계정으로 로그인하면 열린다
- `/api`와 `/v3` 요청은 개발 서버가 백엔드로 넘긴다. 주소가 다르면 `BACKEND_URL`로 바꾼다

## 테스트 데이터

`.env`의 `DEMO_PASSWORD`를 채우고 켜면 테스트 회원 12명(`demo01@example.com`~`demo12@example.com`)과 지난 60일의 충전·송금 약 330건을 한 번만 만든다.
비밀번호는 모두 `DEMO_PASSWORD`이고, 거래는 `demo01`이 가장 많다. 실제 서비스 코드로 만들어 원장과 잔액이 맞는다.
`DEMO_PASSWORD`를 계속 넣어 두면 관리자의 API 문서 화면이 테스트 회원 로그인 칸을 미리 채운다. 이 값은 관리자에게만 준다.
원장은 지울 수 없으므로 되돌리려면 DB를 백업에서 복구해야 한다.

## 일 마감 정산

매일 00:30에 전날을 정산한다. 밀린 날이 있으면 오래된 날부터 차례로 하고, 서버가 죽으면 멈춘 곳부터 이어서 한다.
DB가 죽었을 때는 마지막 커밋의 결과를 알 수 없어 그날을 처음부터 다시 정산한다.
돈이 맞지 않으면 `MISMATCH`로 멈추고, 관리자가 원인을 확인해 다시 실행할 때까지 다음 날로 넘어가지 않는다.
서버 한 대에서만 켜는 것을 전제로 한다.

## 테스트

```bash
./gradlew test            # Testcontainers가 MySQL을 직접 띄우므로 Docker만 켜져 있으면 된다
cd frontend && npm test   # 화면
```

오래 걸리는 측정은 따로 실행한다.

```bash
./gradlew loadTest        # 송금 10,000건 동시 실행
./gradlew crashTest       # 송금과 정산 도중에 서버와 MySQL을 강제 종료하고 돈이 맞는지 확인
./gradlew lockBenchmark   # 락 전략 3가지 비교. docs/performance/lock-strategy.md 참고
```

실제 서버에 초당 송금을 보내 처리량과 응답 시간을 재는 방법은 [부하 테스트](performance/load-test.md)에 있다.
