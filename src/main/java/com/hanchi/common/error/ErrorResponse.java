package com.hanchi.common.error;

import com.hanchi.common.web.TraceIdFilter;
import org.slf4j.MDC;

public record ErrorResponse(String code, String message, String traceId) {

    public static ErrorResponse of(ErrorCode errorCode) {
        return of(errorCode, errorCode.message());
    }

    public static ErrorResponse of(ErrorCode errorCode, String message) {
        return new ErrorResponse(errorCode.name(), message, MDC.get(TraceIdFilter.TRACE_ID));
    }
}
