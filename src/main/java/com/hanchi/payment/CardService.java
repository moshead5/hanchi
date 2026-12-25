package com.hanchi.payment;

import com.hanchi.account.AccountRepository;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.member.MemberService;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 결제와 같은 계좌 락을 잡는다. 정지했다는 응답을 받은 뒤에는 그 카드로 돈이 나가지 않는다. */
@Service
public class CardService {

    /** 0으로 시작하는 카드는 없으므로 실제 카드번호와 겹치지 않는다. */
    private static final String PREFIX = "0000";
    private static final long NUMBERS = 1_000_000_000_000L;

    private final PaymentCardRepository cardRepository;
    private final AccountRepository accountRepository;
    private final MemberService memberService;
    private final LockRetry lockRetry;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    CardService(PaymentCardRepository cardRepository, AccountRepository accountRepository,
            MemberService memberService, LockRetry lockRetry, Clock clock) {
        this.cardRepository = cardRepository;
        this.accountRepository = accountRepository;
        this.memberService = memberService;
        this.lockRetry = lockRetry;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CardResponse get(Long memberId, String accountNo) {
        return accountRepository.findOwnedId(accountNo, memberId)
                .map(this::find)
                .map(CardResponse::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
    }

    /** 이미 카드가 있으면 그 카드를 준다. 응답을 못 받고 다시 요청해도 번호가 바뀌지 않는다. */
    public CardResponse issue(Long memberId, String accountNo) {
        return change(memberId, accountNo, accountId -> cardRepository.findByAccountId(accountId)
                .orElseGet(() -> cardRepository.save(new PaymentCard(accountId, newCardNo(), now()))));
    }

    /** 번호가 새어 나갔을 때 쓴다. 옛 번호는 바로 쓸 수 없고, 정지한 카드였어도 새 번호는 사용 중이 된다. */
    public CardResponse reissue(Long memberId, String accountNo) {
        return change(memberId, accountNo, accountId -> {
            PaymentCard card = find(accountId);
            card.reissue(newCardNo(), now());
            return card;
        });
    }

    public CardResponse changeStatus(Long memberId, String accountNo, CardStatus status) {
        return change(memberId, accountNo, accountId -> {
            PaymentCard card = find(accountId);
            card.changeStatus(status);
            return card;
        });
    }

    private CardResponse change(Long memberId, String accountNo, Function<Long, PaymentCard> work) {
        memberService.requireActive(memberId);
        return lockRetry.execute(() -> {
            Long accountId = accountRepository.findOwnedId(accountNo, memberId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
            accountRepository.findByIdForUpdate(accountId).orElseThrow();
            return CardResponse.from(work.apply(accountId));
        });
    }

    private PaymentCard find(Long accountId) {
        return cardRepository.findByAccountId(accountId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CARD_NOT_FOUND));
    }

    private LocalDateTime now() {
        return TimeConfig.now(clock);
    }

    private String newCardNo() {
        String cardNo;
        do {
            cardNo = PREFIX + "%012d".formatted(random.nextLong(NUMBERS));
        } while (cardRepository.existsByCardNo(cardNo));
        return cardNo;
    }
}
