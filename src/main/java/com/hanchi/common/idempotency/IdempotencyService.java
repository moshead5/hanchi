package com.hanchi.common.idempotency;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * 같은 멱등키는 한 번만 처리하고 최초 응답을 돌려준다. 처리하는 쪽은 다음 순서를 지켜야 한다.
 * <ol>
 *   <li>계좌를 잠근다. 같은 키로 동시에 들어온 요청은 여기서 차례로 기다린다.
 *   <li>{@link #findReplay}로 키를 다시 조회한다. 기다리는 동안 앞 요청이 끝났을 수 있다.
 *   <li>처리한 뒤 같은 트랜잭션에서 {@link #save}로 응답을 저장한다. 거절되면 키도 남지 않는다.
 * </ol>
 * 키를 먼저 저장하고 유니크 제약으로 막으면, 첫 요청이 거절될 때 기다리던 요청끼리 데드락이 난다. (기획서 4.4)
 */
@Service
public class IdempotencyService {

    private static final Pattern KEY_PATTERN = Pattern.compile("[\\x21-\\x7E]{1,64}");

    private final IdempotencyKeyRepository repository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    IdempotencyService(IdempotencyKeyRepository repository, JsonMapper jsonMapper, Clock clock) {
        this.repository = repository;
        // 기본 설정은 저장된 시각을 UTC로 바꿔 읽어서 최초 응답과 표기가 달라진다.
        this.jsonMapper = jsonMapper.rebuild()
                .disable(DateTimeFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .build();
        this.clock = clock;
    }

    /** @param operation 메서드와 경로. 예: "POST /api/v1/transfers" */
    public IdempotentRequest request(Long memberId, String key, String operation, Object body) {
        if (key == null || key.isBlank()) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        }
        if (!KEY_PATTERN.matcher(key).matches()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST,
                    "Idempotency-Key는 공백 없는 영문, 숫자, 기호 1~64자여야 합니다.");
        }
        return new IdempotentRequest(memberId, key, sha256(operation + "\n" + jsonMapper.writeValueAsString(body)));
    }

    /** 이미 처리한 키면 바로 최초 응답을 주고, 아니면 work를 실행한다. */
    public <T> IdempotentResult<T> execute(
            IdempotentRequest request, Class<T> responseType, Supplier<IdempotentResult<T>> work) {
        Optional<IdempotentResult<T>> replay = findReplay(request, responseType);
        if (replay.isPresent()) {
            return replay.get();
        }
        try {
            return work.get();
        } catch (DataIntegrityViolationException e) {
            // 같은 키를 다른 계좌로 동시에 보내면 서로 다른 락을 잡으므로 유니크 제약이 마지막으로 막는다.
            return findReplay(request, responseType).orElseThrow(() -> e);
        }
    }

    public <T> Optional<IdempotentResult<T>> findReplay(IdempotentRequest request, Class<T> responseType) {
        return repository.findByMemberIdAndIdemKey(request.memberId(), request.key()).map(saved -> {
            if (!saved.getRequestHash().equals(request.hash())) {
                throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            // MySQL의 JSON 타입은 항목 순서를 바꿔 저장하므로, 문자열이 아닌 객체로 되돌려 최초 응답과 같게 만든다.
            return IdempotentResult.replayed(jsonMapper.readValue(saved.getResponseBody(), responseType));
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(IdempotentRequest request, Long transactionId, Object response) {
        repository.save(new IdempotencyKey(
                request, transactionId, jsonMapper.writeValueAsString(response), TimeConfig.now(clock)));
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
