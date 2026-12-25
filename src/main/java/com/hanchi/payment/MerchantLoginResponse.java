package com.hanchi.payment;

import io.swagger.v3.oas.annotations.media.Schema;

public record MerchantLoginResponse(
        @Schema(description = "회원을 구분하는 값. 같은 회원이면 늘 같다.", example = "12")
        String memberId,

        @Schema(description = "회원 이름", example = "김한치")
        String name,

        @Schema(description = "결제에 쓸 카드번호 16자리", example = "0000123456789012")
        String cardNo,

        @Schema(description = "여러 사람이 함께 쓰는 체험 회원이면 true", example = "false")
        boolean trial) {

    @Override
    public String toString() {
        return "MerchantLoginResponse[***]";
    }
}
