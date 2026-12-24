package com.hanchi.simulation;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

/** 결과는 메모리에만 두므로 서버를 다시 켜면 READY로 돌아간다. */
public record SimulationResponse(
        @Schema(description = "READY는 아직 실행하지 않음, RUNNING은 실행 중, COMPLETED는 끝남, FAILED는 도중에 멈춤",
                example = "COMPLETED")
        SimulationStatus status,

        @Schema(description = "보낼 송금 수", example = "1000")
        int total,

        @Schema(description = "동시에 처리하는 송금 수", example = "8")
        int concurrency,

        @Schema(description = "성공한 송금 수", example = "1000")
        int succeeded,

        @Schema(description = "거절된 송금 수. 계좌가 정지됐거나 1일 한도를 넘으면 거절된다", example = "0")
        int rejected,

        @Schema(description = "시작한 시각. READY면 null", example = "2027-01-10T14:30:00+09:00")
        OffsetDateTime startedAt,

        @Schema(description = "시연용 계좌. 아직 실행하지 않았거나 계좌를 준비하는 동안에는 비어 있다")
        List<Account> accounts,

        @Schema(description = "지금까지 성공한 송금. 끝난 순서")
        List<Transfer> transfers,

        @Schema(description = "끝난 뒤 확인한 결과. 끝나기 전이거나 도중에 멈췄으면 null")
        Result result) {

    @Schema(name = "SimulationAccount")
    public record Account(
            @Schema(description = "계좌번호 12자리", example = "183920475612")
            String accountNo,

            @Schema(description = "시작할 때 잔액(원)", example = "100000")
            long startBalance,

            @Schema(description = "DB에서 읽은 잔액(원). 실행 중에는 조회한 순간, 끝난 뒤에는 끝났을 때의 잔액이다",
                    example = "103500")
            long balance) {
    }

    @Schema(name = "SimulationResult")
    public record Result(
            @Schema(description = "송금에 걸린 시간(밀리초). 계좌를 준비하고 확인한 시간은 뺀다", example = "1840")
            long elapsedMs,

            @Schema(description = "DB에 기록된 송금 수. 성공한 수와 같아야 한다", example = "1000")
            int recorded,

            @Schema(description = "잔액이 틀린 계좌 수. 성공한 송금을 따로 더하고 뺀 값과 DB의 잔액을 비교한다", example = "0")
            int wrongAccounts) {
    }

    @Schema(name = "SimulationTransfer")
    public record Transfer(
            @Schema(description = "보낸 계좌. accounts의 몇 번째인지 0부터 센다", example = "3")
            int from,

            @Schema(description = "받은 계좌. accounts의 몇 번째인지 0부터 센다", example = "17")
            int to,

            @Schema(description = "보낸 금액(원)", example = "700")
            long amount) {
    }
}
