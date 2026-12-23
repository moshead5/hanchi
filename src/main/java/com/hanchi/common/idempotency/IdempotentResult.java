package com.hanchi.common.idempotency;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** replayed가 true면 새로 처리하지 않고 저장해 둔 최초 응답이다. */
public record IdempotentResult<T>(T response, boolean replayed) {

    public static final String REPLAYED_HEADER = "Idempotency-Replayed";

    public static <T> IdempotentResult<T> created(T response) {
        return new IdempotentResult<>(response, false);
    }

    static <T> IdempotentResult<T> replayed(T response) {
        return new IdempotentResult<>(response, true);
    }

    public ResponseEntity<T> toResponseEntity() {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.CREATED);
        if (replayed) {
            builder.header(REPLAYED_HEADER, "true");
        }
        return builder.body(response);
    }
}
