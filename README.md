# 한치 (hanchi)

동시 요청과 장애에도 1원이 틀리지 않는 것을 목표로 하는 가상 머니 송금·정산 백엔드.

> 가상 머니를 쓰는 학습용 프로젝트입니다. 실제 금융 서비스가 아닙니다.

## 기술

Java 21, Spring Boot 4.2, Spring Data JPA, Spring Security(JWT), Flyway, MySQL 8.4, Testcontainers

## 실행

Docker와 JDK 21이 필요합니다.

```bash
cp .env.example .env      # 비밀번호, JWT_SECRET, 첫 관리자 계정을 채운다
docker compose up -d --wait
./gradlew bootRun
```

- Swagger UI: http://localhost:8080/swagger-ui.html
  (`API_DOCS_PUBLIC=true`일 때만 열린다. 기본은 관리자만 `/v3/api-docs`를 읽을 수 있다)
- 상태 확인: http://localhost:8080/actuator/health

## 테스트

```bash
./gradlew test
```

Testcontainers가 MySQL을 직접 띄우므로 Docker만 켜져 있으면 됩니다.

## 진행 상황

| 주차 | 작업 | 상태 |
| --- | --- | --- |
| 1 | 프로젝트 구성, Flyway, CI, 회원·인증 | 구현 |
| 2 | 계좌, 충전, 원장, 송금, 거래 내역 | 구현 |
| 3 | 락 전략 비교, 멱등성, 동시성 테스트 | 멱등성 구현 |
| 4 | 배포, HTTPS, 모니터링, 1차 부하 측정 | 예정 |
| 5 | Outbox, Kafka, 알림, 송금 취소 | 예정 |
| 6 | 정산 배치, 대사, 재시작 | 예정 |
| 7 | 병목 개선, 2차 부하 측정 | 예정 |

개발일지는 [docs/devlog](docs/devlog)에 있습니다.
