package com.hanchi.ledger;

import com.hanchi.account.AccountRepository;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EntryService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository entryRepository;

    EntryService(AccountRepository accountRepository, LedgerEntryRepository entryRepository) {
        this.accountRepository = accountRepository;
        this.entryRepository = entryRepository;
    }

    /** 다음 페이지가 있는지 알기 위해 한 건 더 읽는다. */
    @Transactional(readOnly = true)
    public EntryListResponse list(Long memberId, String accountNo, Long cursor, int size) {
        Long accountId = accountRepository.findOwnedId(accountNo, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND));
        List<EntryRow> rows = entryRepository.findPage(
                accountId, cursor == null ? Long.MAX_VALUE : cursor, Limit.of(size + 1));

        boolean hasNext = rows.size() > size;
        List<EntryResponse> entries = rows.stream().limit(size).map(EntryResponse::from).toList();
        return new EntryListResponse(entries, hasNext ? entries.getLast().entryId() : null, hasNext);
    }
}
