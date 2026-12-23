package com.hanchi.common.idempotency;

/** hash는 메서드, 경로, 본문의 SHA-256. 같은 키로 다른 내용을 보냈는지 가려낸다. */
public record IdempotentRequest(Long memberId, String key, String hash) {
}
