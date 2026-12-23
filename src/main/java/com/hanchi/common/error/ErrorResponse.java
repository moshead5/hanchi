package com.hanchi.common.error;

import com.hanchi.common.web.TraceIdFilter;
import io.swagger.v3.oas.annotations.media.Schema;
import org.slf4j.MDC;

public record ErrorResponse(
        @Schema(description = "오류 코드", example = "INVALID_REQUEST")
        String code,

        @Schema(description = "사용자에게 보여줄 메시지", example = "입력값이 올바르지 않습니다.")
        String message,

        @Schema(description = "로그를 찾을 때 쓰는 추적 ID", example = "4bf92f3577b34da6a3ce929d0e0e4736")
        String traceId) {

    public static ErrorResponse of(ErrorCode errorCode) {
        return of(errorCode, errorCode.message());
    }

    public static ErrorResponse of(ErrorCode errorCode, String message) {
        return new ErrorResponse(errorCode.name(), message, MDC.get(TraceIdFilter.TRACE_ID));
    }
}
