package com.hanchi.payment;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.payment.PaymentRecords.Row;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public record PaymentRecordListResponse(
        @Schema(description = "먼저 처리한 순서의 결제와 환불")
        List<Item> records,

        @Schema(description = "다음 목록을 볼 때 cursor로 보낼 값. 마지막이면 null", example = "10521")
        Long nextCursor) {

    @Schema(name = "PaymentRecord")
    public record Item(
            @Schema(description = "PAYMENT 결제, REFUND 환불", example = "REFUND")
            String type,

            @Schema(description = "가맹점의 주문번호", example = "20270110001")
            String orderId,

            @Schema(description = "환불 키. 결제면 null", example = "cancel:1024")
            String refundKey,

            @Schema(description = "결제하거나 돌려준 금액(원)", example = "54400")
            long amount,

            @Schema(description = "거래번호", example = "01KD5B3V7Q8M2N4P6R9S1T5W0X")
            String txId,

            @Schema(description = "처리한 시각", example = "2027-01-10T12:30:01+09:00")
            OffsetDateTime createdAt) {
    }

    static PaymentRecordListResponse of(List<Row> rows, int size) {
        List<Row> page = rows.size() > size ? rows.subList(0, size) : rows;
        return new PaymentRecordListResponse(
                page.stream().map(row -> new Item(row.type(), row.orderId(), row.refundKey(), row.amount(),
                        row.txNo(), TimeConfig.toOffset(row.createdAt()))).toList(),
                rows.size() > size ? page.getLast().transactionId() : null);
    }
}
