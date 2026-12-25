package com.hanchi.payment;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 회원이 아니라 가맹점 서버가 부른다. 비밀 키는 PaymentSecurityConfig가 확인한다. */
@Tag(name = ApiTags.PAYMENT)
@SecurityRequirement(name = OpenApiConfig.MERCHANT)
@RestController
@RequestMapping("/api/v1")
public class PaymentController {

    /** 주문번호와 환불 키의 형식. DB의 열이 ASCII다. */
    static final String ID = "[\\x21-\\x7E]{1,64}";
    private static final String ID_MESSAGE = "주문번호는 공백 없는 영문, 숫자, 기호 1~64자여야 합니다.";

    private final PaymentService paymentService;

    PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Operation(summary = "결제 승인",
            description = "카드의 계좌에서 돈을 빼고 결과를 준다. 잔액 부족 같은 거절도 200으로 답하고 outcome으로 구분한다. "
                    + "같은 주문번호로 다시 보내면 처음 결과를 그대로 준다. 응답을 못 받았거나 5xx면 결제 조회로 확인한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/payments/approve")
    public ApprovePaymentResponse approve(@AuthenticationPrincipal MerchantPrincipal merchant,
            @Valid @RequestBody ApprovePaymentRequest request) {
        return paymentService.approve(merchant, request);
    }

    @Operation(summary = "결제 조회", description = "주문의 결과를 조회한다. 받은 적 없는 주문도 200으로 답하고 status로 구분한다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @GetMapping("/payments/{orderId}")
    public PaymentResponse get(@AuthenticationPrincipal MerchantPrincipal merchant,
            @Parameter(description = "가맹점의 주문번호")
            @PathVariable @Pattern(regexp = ID, message = ID_MESSAGE) String orderId) {
        return paymentService.get(merchant, orderId);
    }

    @Operation(summary = "하루치 결제와 환불",
            description = "그날 처리한 결제와 환불을 500건씩 준다. 가맹점이 자기 기록과 매일 대조하는 데 쓴다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @GetMapping("/payments")
    public PaymentRecordListResponse list(@AuthenticationPrincipal MerchantPrincipal merchant,
            @Parameter(description = "날짜(한국 시각). 예: 2027-01-10") @RequestParam LocalDate date,
            @Parameter(description = "이전 응답의 nextCursor") @RequestParam(defaultValue = "0") long cursor) {
        return paymentService.list(merchant, date, cursor);
    }

    @Operation(summary = "결제 막기",
            description = "받은 적 없는 주문을 막아, 늦게 도착한 승인 요청도 거절하게 한다. 조회에서 NOT_FOUND를 받은 주문을 "
                    + "실패로 정리하기 전에 부른다. 이미 승인했으면 막지 않고 blocked를 false로 준다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/payments/{orderId}/block")
    public BlockPaymentResponse block(@AuthenticationPrincipal MerchantPrincipal merchant,
            @Parameter(description = "가맹점의 주문번호")
            @PathVariable @Pattern(regexp = ID, message = ID_MESSAGE) String orderId) {
        return paymentService.block(merchant, orderId);
    }

    @Operation(summary = "결제 환불",
            description = "결제한 계좌로 전부 또는 일부를 돌려준다. 같은 환불 키로 다시 보내면 한 번만 돌려준다. "
                    + "돌려줄 수 없어도 200으로 답하고 done으로 구분한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping("/refunds")
    public RefundPaymentResponse refund(@AuthenticationPrincipal MerchantPrincipal merchant,
            @Valid @RequestBody RefundPaymentRequest request) {
        return paymentService.refund(merchant, request);
    }
}
