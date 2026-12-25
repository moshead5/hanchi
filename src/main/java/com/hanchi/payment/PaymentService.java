package com.hanchi.payment;

import com.hanchi.account.Account;
import com.hanchi.account.AccountRepository;
import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.AccountGate;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.ledger.Ledger;
import com.hanchi.ledger.LedgerTransaction;
import com.hanchi.ledger.LedgerTransactionRepository;
import com.hanchi.member.MemberService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 가맹점 서버가 부르는 결제. 응답을 못 받은 가맹점이 나중에 물어보거나 다시 보내도 답이 달라지지 않아야 한다.
 * <ul>
 *   <li>주문의 첫 결과(승인, 거절, 막기)를 저장하고 바꾸지 않는다. 셋이 동시에 와도 유니크 제약이 하나만 남긴다.
 *   <li>돈과 결과를 한 트랜잭션으로 저장한다. 진 쪽은 롤백되어 돈도 움직이지 않는다.
 *   <li>거절은 오류가 아니라 결과다. 5xx는 결과를 모른다는 뜻으로만 쓴다.
 * </ul>
 */
@Service
public class PaymentService {

    static final String CARD_NOT_FOUND = "CARD_NOT_FOUND";

    private static final int PAGE_SIZE = 500;

    private final PaymentRepository paymentRepository;
    private final PaymentRefundRepository refundRepository;
    private final PaymentRecords records;
    private final PaymentCardRepository cardRepository;
    private final AccountRepository accountRepository;
    private final LedgerTransactionRepository transactionRepository;
    private final Ledger ledger;
    private final MemberService memberService;
    private final AccountGate accountGate;
    private final LockRetry lockRetry;
    private final PolicyProperties policy;
    private final Clock clock;

    PaymentService(PaymentRepository paymentRepository, PaymentRefundRepository refundRepository,
            PaymentRecords records, PaymentCardRepository cardRepository, AccountRepository accountRepository,
            LedgerTransactionRepository transactionRepository, Ledger ledger, MemberService memberService,
            AccountGate accountGate, LockRetry lockRetry, PolicyProperties policy, Clock clock) {
        this.paymentRepository = paymentRepository;
        this.refundRepository = refundRepository;
        this.records = records;
        this.cardRepository = cardRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledger = ledger;
        this.memberService = memberService;
        this.accountGate = accountGate;
        this.lockRetry = lockRetry;
        this.policy = policy;
        this.clock = clock;
    }

    public ApprovePaymentResponse approve(MerchantPrincipal merchant, ApprovePaymentRequest request) {
        String hash = MerchantKey.hash(request.amount() + "\n" + request.cardNumber());
        Payment payment = find(merchant, request.orderId())
                .orElseGet(() -> firstResult(merchant, request.orderId(), () -> process(merchant, request, hash)));
        if (payment.getStatus() != PaymentStatus.BLOCKED && !payment.getRequestHash().equals(hash)) {
            // 처음 결과를 주면 다른 결제가 승인된 것으로 잘못 알게 된다.
            return new ApprovePaymentResponse(PaymentStatus.DECLINED.name(), null, "ORDER_ID_REUSED");
        }
        return payment.getStatus() == PaymentStatus.APPROVED
                ? new ApprovePaymentResponse(PaymentStatus.APPROVED.name(), txNo(payment.getTransactionId()), null)
                : new ApprovePaymentResponse(PaymentStatus.DECLINED.name(), null, payment.getReason());
    }

    public PaymentResponse get(MerchantPrincipal merchant, String orderId) {
        return find(merchant, orderId)
                .map(payment -> payment.getStatus() == PaymentStatus.APPROVED
                        ? new PaymentResponse("APPROVED", txNo(payment.getTransactionId()), null)
                        : new PaymentResponse("FAILED", null, payment.getReason()))
                .orElseGet(() -> new PaymentResponse("NOT_FOUND", null, null));
    }

    public PaymentRecordListResponse list(MerchantPrincipal merchant, LocalDate date, long cursor) {
        return PaymentRecordListResponse.of(records.find(merchant, date, cursor, PAGE_SIZE + 1), PAGE_SIZE);
    }

    /** 결제를 처리하는 중이면 그 결과가 나올 때까지 유니크 제약에서 기다린다. */
    public BlockPaymentResponse block(MerchantPrincipal merchant, String orderId) {
        Payment payment = find(merchant, orderId).orElseGet(() -> firstResult(merchant, orderId,
                () -> lockRetry.execute(() -> paymentRepository.saveAndFlush(
                        Payment.blocked(merchant.id(), orderId, TimeConfig.now(clock))))));
        return new BlockPaymentResponse(payment.getStatus() != PaymentStatus.APPROVED);
    }

    /** 먼저 저장한 다른 요청이 있으면 유니크 제약에 걸려 모두 취소되므로, 그 요청의 결과를 쓴다. */
    private Payment firstResult(MerchantPrincipal merchant, String orderId, Supplier<Payment> work) {
        try {
            return work.get();
        } catch (DataIntegrityViolationException e) {
            return find(merchant, orderId).orElseThrow(() -> e);
        }
    }

    private Payment process(MerchantPrincipal merchant, ApprovePaymentRequest request, String hash) {
        // 카드번호 열은 ASCII라서 한글이 섞인 값으로 조회하면 DB 오류가 난다.
        Optional<String> accountNo = request.cardNumber().matches("\\d{16}")
                ? cardRepository.findAccountNo(request.cardNumber()) : Optional.empty();
        if (accountNo.isEmpty()) {
            return lockRetry.execute(() -> decline(merchant, request, hash, CARD_NOT_FOUND));
        }
        return accountGate.execute(accountNo.get(),
                () -> lockRetry.execute(() -> payInTransaction(merchant, request, hash, accountNo.get())));
    }

    private Payment payInTransaction(
            MerchantPrincipal merchant, ApprovePaymentRequest request, String hash, String accountNo) {
        Account payer = accountRepository.findUserAccountId(accountNo)
                .flatMap(accountRepository::findByIdForUpdate).orElseThrow();
        // 같은 주문이 동시에 왔으면 앞 요청이 락을 쥔 동안 끝냈을 수 있다.
        Optional<Payment> first = find(merchant, request.orderId());
        if (first.isPresent()) {
            return first.get();
        }
        // 자정 전후로 락을 기다린 거래의 원장 순서와 기준일이 뒤바뀌지 않도록 락을 얻은 뒤 시각을 정한다.
        LocalDateTime now = TimeConfig.now(clock);
        try {
            check(payer, request, now);
        } catch (BusinessException e) {
            return decline(merchant, request, hash, e.errorCode().name());
        }
        LedgerTransaction transaction =
                ledger.pay(payer, merchant.salesAccountId(), merchant.name(), request.amount(), now);
        return paymentRepository.saveAndFlush(Payment.approved(merchant.id(), request.orderId(), hash, payer.getId(),
                transaction.getId(), request.amount(), now));
    }

    private void check(Account payer, ApprovePaymentRequest request, LocalDateTime now) {
        // 락을 기다리는 동안 카드번호가 바뀌었거나 정지됐을 수 있다.
        PaymentCard card = cardRepository.findByCardNo(request.cardNumber())
                .orElseThrow(() -> new BusinessException(ErrorCode.CARD_NOT_FOUND));
        if (card.getStatus() != CardStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.CARD_FROZEN);
        }
        memberService.requireActive(payer.getMemberId());
        payer.requireActive();
        if (request.amount() > policy.maxPaymentAmount()) {
            throw new BusinessException(ErrorCode.PAYMENT_LIMIT_EXCEEDED);
        }
        if (payer.getBalance() < request.amount()) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }
        long usedToday = transactionRepository.sumSpent(payer.getId(), now.toLocalDate());
        if (usedToday + request.amount() > payer.getDailyLimit()) {
            throw new BusinessException(ErrorCode.DAILY_LIMIT_EXCEEDED);
        }
    }

    private Payment decline(MerchantPrincipal merchant, ApprovePaymentRequest request, String hash, String reason) {
        return paymentRepository.saveAndFlush(Payment.declined(
                merchant.id(), request.orderId(), hash, reason, request.amount(), TimeConfig.now(clock)));
    }

    /** 송금 취소처럼, 정지된 계좌와 잠긴 회원에게도 돌려준다. */
    public RefundPaymentResponse refund(MerchantPrincipal merchant, RefundPaymentRequest request) {
        Optional<Payment> payment = find(merchant, request.orderId())
                .filter(found -> found.getStatus() == PaymentStatus.APPROVED)
                .filter(found -> txNo(found.getTransactionId()).equals(request.pgTxId()));
        if (payment.isEmpty()) {
            return RefundPaymentResponse.rejected("PAYMENT_NOT_FOUND");
        }
        Long paymentId = payment.get().getId();
        Long accountId = payment.get().getAccountId();
        String accountNo = accountRepository.findById(accountId).orElseThrow().getAccountNo();
        return accountGate.execute(accountNo,
                () -> lockRetry.execute(() -> refundInTransaction(merchant, request, paymentId, accountId)));
    }

    private RefundPaymentResponse refundInTransaction(
            MerchantPrincipal merchant, RefundPaymentRequest request, Long paymentId, Long accountId) {
        Account payer = accountRepository.findByIdForUpdate(accountId).orElseThrow();
        Optional<PaymentRefund> replay =
                refundRepository.findByMerchantIdAndRefundKey(merchant.id(), request.refundKey());
        if (replay.isPresent()) {
            PaymentRefund refund = replay.get();
            return refund.getPaymentId().equals(paymentId) && refund.getAmount() == request.amount()
                    ? new RefundPaymentResponse(true, txNo(refund.getTransactionId()), null)
                    : RefundPaymentResponse.rejected("REFUND_KEY_REUSED");
        }
        // 환불 합계는 계좌를 잠근 뒤에 읽어야 동시에 온 앞의 환불이 보인다.
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        if (payment.getRefundedAmount() + request.amount() > payment.getAmount()) {
            return RefundPaymentResponse.rejected("REFUND_AMOUNT_EXCEEDED");
        }

        LocalDateTime now = TimeConfig.now(clock);
        LedgerTransaction transaction =
                ledger.refund(payer, merchant.salesAccountId(), merchant.name(), request.amount(), now);
        payment.addRefund(request.amount());
        refundRepository.save(new PaymentRefund(
                merchant.id(), request.refundKey(), paymentId, transaction.getId(), request.amount(), now));
        return new RefundPaymentResponse(true, transaction.getTxNo(), null);
    }

    private Optional<Payment> find(MerchantPrincipal merchant, String orderId) {
        return paymentRepository.findByMerchantIdAndOrderId(merchant.id(), orderId);
    }

    private String txNo(Long transactionId) {
        return transactionRepository.findById(transactionId).orElseThrow().getTxNo();
    }
}
