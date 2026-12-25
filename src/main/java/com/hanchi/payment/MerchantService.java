package com.hanchi.payment;

import com.hanchi.account.AccountRepository;
import com.hanchi.account.AccountService;
import com.hanchi.admin.AuditAction;
import com.hanchi.admin.AuditRecorder;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MerchantService {

    private final MerchantRepository merchantRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;
    private final AuditRecorder auditRecorder;
    private final Clock clock;

    MerchantService(MerchantRepository merchantRepository, AccountRepository accountRepository,
            AccountService accountService, AuditRecorder auditRecorder, Clock clock) {
        this.merchantRepository = merchantRepository;
        this.accountRepository = accountRepository;
        this.accountService = accountService;
        this.auditRecorder = auditRecorder;
        this.clock = clock;
    }

    @Transactional
    public MerchantKeyResponse create(Long adminId, CreateMerchantRequest request) {
        Long payoutAccountId = accountRepository.findUserAccountId(request.payoutAccountNo())
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
        String apiKey = MerchantKey.create();
        Merchant merchant = merchantRepository.save(new Merchant(request.name().strip(), MerchantKey.hash(apiKey),
                accountService.openSales(), payoutAccountId, TimeConfig.now(clock)));
        record(adminId, AuditAction.MERCHANT_CREATE, merchant);
        return new MerchantKeyResponse(merchant.getId(), apiKey);
    }

    /** 옛 키는 바로 쓸 수 없다. */
    @Transactional
    public MerchantKeyResponse reissueKey(Long adminId, Long merchantId) {
        Merchant merchant = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MERCHANT_NOT_FOUND));
        String apiKey = MerchantKey.create();
        merchant.changeKey(MerchantKey.hash(apiKey));
        record(adminId, AuditAction.MERCHANT_KEY_REISSUE, merchant);
        return new MerchantKeyResponse(merchantId, apiKey);
    }

    /** 비밀 키가 맞는 가맹점. 없으면 빈 값 */
    @Transactional(readOnly = true)
    public Optional<MerchantPrincipal> authenticate(String apiKey) {
        return merchantRepository.findByApiKeyHash(MerchantKey.hash(apiKey)).map(merchant ->
                new MerchantPrincipal(merchant.getId(), merchant.getName(), merchant.getSalesAccountId()));
    }

    @Transactional(readOnly = true)
    public MerchantListResponse list() {
        return new MerchantListResponse(merchantRepository.findRows().stream().map(MerchantResponse::from).toList());
    }

    private void record(Long adminId, AuditAction action, Merchant merchant) {
        Long payoutAccountId = merchant.getPayoutAccountId();
        auditRecorder.record(adminId, action, accountRepository.findById(payoutAccountId).orElseThrow().getMemberId(),
                payoutAccountId, "가맹점 " + merchant.getName());
    }
}
