package com.hanchi.common.error;

import com.hanchi.common.ratelimit.RateLimitExceededException;
import java.sql.SQLTransientConnectionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(RateLimitExceededException.class)
    ResponseEntity<ErrorResponse> handleRateLimit(RateLimitExceededException e) {
        return ResponseEntity.status(e.errorCode().status())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds()))
                .body(ErrorResponse.of(e.errorCode(), e.getMessage()));
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        ErrorCode code = e.errorCode();
        return ResponseEntity.status(code.status()).body(ErrorResponse.of(code, e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        if (isBeforeTransaction(e)) {
            log.warn("DB 연결을 얻지 못해 요청을 거절합니다. 원인={}", NestedExceptionUtils.getMostSpecificCause(e).toString());
            ErrorCode code = ErrorCode.TEMPORARILY_BUSY;
            return ResponseEntity.status(code.status()).body(ErrorResponse.of(code));
        }
        log.error("처리하지 못한 예외", e);
        return ResponseEntity.internalServerError().body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR));
    }

    /**
     * 트랜잭션을 시작하지 못했거나 커넥션 풀에서 연결을 얻지 못했으면 아무것도 처리하지 않은 것이다.
     * 처리하던 중에 연결이 끊기면 커밋됐는지 알 수 없으므로 여기에 넣지 않는다. 화면은 503을 처리되지 않은 것으로 본다.
     */
    private static boolean isBeforeTransaction(Exception e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof CannotCreateTransactionException || cause instanceof SQLTransientConnectionException) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        FieldError error = e.getBindingResult().getFieldError();
        String message = error == null
                ? ErrorCode.INVALID_REQUEST.message()
                : error.getField() + ": " + error.getDefaultMessage();
        return ResponseEntity.status(status).body(ErrorResponse.of(ErrorCode.INVALID_REQUEST, message));
    }

    /** 잘못된 JSON, 없는 경로, 지원하지 않는 메서드 등 Spring MVC가 던지는 예외도 같은 형식으로 응답한다. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("처리하지 못한 예외", e);
        }
        return ResponseEntity.status(status).headers(headers).body(ErrorResponse.of(codeOf(status)));
    }

    private static ErrorCode codeOf(HttpStatusCode status) {
        if (status.is5xxServerError()) {
            return ErrorCode.INTERNAL_ERROR;
        }
        return status.isSameCodeAs(HttpStatus.NOT_FOUND) ? ErrorCode.NOT_FOUND : ErrorCode.INVALID_REQUEST;
    }
}
