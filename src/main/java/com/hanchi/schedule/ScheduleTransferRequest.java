package com.hanchi.schedule;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ScheduleTransferRequest(
        @Schema(description = "본인 계좌번호", example = "183920475612")
        @NotBlank(message = "보내는 계좌번호를 입력해 주세요.")
        String fromAccountNo,

        @Schema(description = "받는 계좌번호", example = "604817293350")
        @NotBlank(message = "받는 계좌번호를 입력해 주세요.")
        String toAccountNo,

        @Schema(description = "1~2,000,000원", example = "50000")
        @NotNull(message = "금액을 입력해 주세요.")
        @Positive(message = "금액은 1원 이상이어야 합니다.")
        Long amount,

        @Schema(description = "받는 분에게 표시할 메모. 최대 50자", example = "월세")
        @Size(max = 50, message = "메모는 최대 50자입니다.")
        String memo,

        @Schema(description = "ONCE는 한 번, MONTHLY는 매달 같은 날", example = "MONTHLY")
        @NotNull(message = "한 번 보낼지 매달 보낼지 골라 주세요.")
        RepeatType repeat,

        @Schema(description = "처음 보낼 날짜. 오늘부터 1년 안", example = "2027-01-25")
        @NotNull(message = "보낼 날짜를 골라 주세요.")
        LocalDate date,

        @Schema(description = "보낼 시각. 0~23시", example = "9")
        @NotNull(message = "보낼 시각을 골라 주세요.")
        @Min(value = 0, message = "시각은 0~23시여야 합니다.")
        @Max(value = 23, message = "시각은 0~23시여야 합니다.")
        Integer hour) {
}
