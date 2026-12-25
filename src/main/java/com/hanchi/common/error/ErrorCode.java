package com.hanchi.common.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."),
    IDEMPOTENCY_KEY_REQUIRED(HttpStatus.BAD_REQUEST, "Idempotency-Key 헤더가 필요합니다."),
    SAME_ACCOUNT(HttpStatus.BAD_REQUEST, "보내는 계좌와 받는 계좌가 같습니다."),
    INVALID_SETTLEMENT_DATE(HttpStatus.BAD_REQUEST, "정산할 수 없는 날짜입니다."),
    LOGIN_CODE_INVALID(HttpStatus.BAD_REQUEST, "로그인 코드가 올바르지 않거나 만료됐습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    MERCHANT_KEY_INVALID(HttpStatus.UNAUTHORIZED, "가맹점의 비밀 키가 올바르지 않습니다."),
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "로그인이 만료됐습니다. 다시 로그인해 주세요."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    TRIAL_NOT_ALLOWED(HttpStatus.FORBIDDEN, "체험 계정으로는 할 수 없습니다."),
    PASSWORD_MISMATCH(HttpStatus.FORBIDDEN, "비밀번호가 올바르지 않습니다."),
    MEMBER_LOCKED(HttpStatus.FORBIDDEN, "잠긴 회원입니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 경로를 찾을 수 없습니다."),
    TRIAL_NOT_READY(HttpStatus.NOT_FOUND, "지금은 체험 계정을 쓸 수 없습니다. 회원가입하면 바로 써 볼 수 있습니다."),
    TRAIN_NOT_READY(HttpStatus.NOT_FOUND, "지금은 기차표를 살 수 없습니다."),
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "계좌를 찾을 수 없습니다."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."),
    CARD_NOT_FOUND(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다."),
    MERCHANT_NOT_FOUND(HttpStatus.NOT_FOUND, "가맹점을 찾을 수 없습니다."),
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND, "거래를 찾을 수 없습니다."),
    SETTLEMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 날짜의 정산이 없습니다."),
    SCHEDULE_NOT_FOUND(HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."),
    DIFF_NOT_FOUND(HttpStatus.NOT_FOUND, "안 맞는 기록을 찾을 수 없습니다."),
    EMAIL_DUPLICATED(HttpStatus.CONFLICT, "이미 가입된 이메일입니다."),
    ACCOUNT_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "만들 수 있는 계좌 수를 넘었습니다."),
    ADMIN_NOT_LOCKABLE(HttpStatus.CONFLICT, "관리자는 잠글 수 없습니다."),
    ACCOUNT_FROZEN(HttpStatus.CONFLICT, "정지된 계좌입니다."),
    INSUFFICIENT_BALANCE(HttpStatus.CONFLICT, "잔액이 부족합니다."),
    CARD_FROZEN(HttpStatus.CONFLICT, "정지된 카드입니다."),
    PAYMENT_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "한 번에 결제할 수 있는 금액을 넘었습니다."),
    DAILY_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "1일 송금 한도를 넘었습니다."),
    SCHEDULE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "한 계좌에 등록할 수 있는 예약 수를 넘었습니다."),
    SCHEDULE_MISSED(HttpStatus.CONFLICT, "보낼 시각보다 하루 넘게 늦어져 보내지 않았습니다."),
    SCHEDULE_ENDED(HttpStatus.CONFLICT, "이미 처리가 끝난 예약입니다."),
    NOT_REVERSIBLE(HttpStatus.CONFLICT, "송금만 취소할 수 있습니다."),
    ALREADY_REVERSED(HttpStatus.CONFLICT, "이미 취소된 송금입니다."),
    PREVIOUS_DAY_NOT_SETTLED(HttpStatus.CONFLICT, "전날 정산이 끝나지 않았습니다."),
    SETTLEMENT_RUNNING(HttpStatus.CONFLICT, "정산이 진행 중입니다."),
    SETTLEMENT_COMPLETED(HttpStatus.CONFLICT, "이미 끝난 정산입니다."),
    SIMULATION_RUNNING(HttpStatus.CONFLICT, "동시 송금 시연이 진행 중입니다."),
    DIFF_ALREADY_RESOLVED(HttpStatus.CONFLICT, "이미 처리한 기록입니다."),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT, "같은 중복 방지 키로 다른 내용을 보냈습니다."),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다."),
    TEMPORARILY_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "요청이 몰리고 있습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }
}
