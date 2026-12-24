package com.hanchi.simulation;

import com.hanchi.account.AccountResponse;
import com.hanchi.account.AccountService;
import com.hanchi.common.config.PolicyProperties;
import com.hanchi.member.Member;
import com.hanchi.member.MemberRepository;
import com.hanchi.member.MemberService;
import com.hanchi.member.SignUpRequest;
import com.hanchi.transfer.ChargeRequest;
import com.hanchi.transfer.ChargeService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 시연에만 쓰는 계좌. 처음 실행할 때 만들고 다음부터 다시 쓰므로, 다른 회원의 잔액은 바뀌지 않는다. */
@Component
class SimulationAccounts {

    static final int COUNT = 20;
    /** 한 번 실행하면 계좌마다 평균 50번, 27,500원쯤 나간다. 그 두 배가 있으면 잔액이 모자랄 일이 거의 없다. */
    private static final long MIN_BALANCE = 60_000;
    private static final long CHARGE = 100_000;

    private final MemberRepository memberRepository;
    private final MemberService memberService;
    private final AccountService accountService;
    private final ChargeService chargeService;
    private final PolicyProperties policy;
    private final JdbcClient jdbc;

    record SimulationAccount(Long memberId, String accountNo) {
    }

    SimulationAccounts(MemberRepository memberRepository, MemberService memberService, AccountService accountService,
            ChargeService chargeService, PolicyProperties policy, JdbcClient jdbc) {
        this.memberRepository = memberRepository;
        this.memberService = memberService;
        this.accountService = accountService;
        this.chargeService = chargeService;
        this.policy = policy;
        this.jdbc = jdbc;
    }

    /** 잔액을 직접 넣으면 원장과 어긋나므로 가입, 개설, 충전을 모두 실제 서비스로 한다. */
    List<SimulationAccount> prepare() {
        List<SimulationAccount> accounts = new ArrayList<>();
        for (int number = 1; accounts.size() < COUNT; number++) {
            Long memberId = member(number);
            List<AccountResponse> opened = new ArrayList<>(accountService.list(memberId).accounts());
            int needed = Math.min(policy.maxAccountsPerMember(), COUNT - accounts.size());
            while (opened.size() < needed) {
                opened.add(accountService.open(memberId));
            }
            for (AccountResponse account : opened.subList(0, needed)) {
                if (account.balance() < MIN_BALANCE) {
                    chargeService.charge(memberId, UUID.randomUUID().toString(),
                            new ChargeRequest(account.accountNo(), CHARGE));
                }
                accounts.add(new SimulationAccount(memberId, account.accountNo()));
            }
        }
        return accounts;
    }

    /**
     * 이메일 형식이 아니라서 회원가입 API로는 만들 수 없는 아이디를 쓴다. 다른 사람이 먼저 가입해 시연용 계좌를
     * 차지하지 못한다. 비밀번호는 무작위로 만들고 버리므로 아무도 로그인할 수 없다.
     */
    private Long member(int number) {
        String id = "simulation-" + number;
        return memberRepository.findByEmail(id).map(Member::getId)
                .orElseGet(() -> memberService.signUp(
                        new SignUpRequest(id, UUID.randomUUID().toString(), "시연용" + number)).memberId());
    }

    /** 쿼리 하나로 읽어 모두 같은 시점의 잔액이 되게 한다. */
    List<Long> balances(List<SimulationAccount> accounts) {
        if (accounts.isEmpty()) {
            return List.of();
        }
        Map<String, Long> balances = new HashMap<>();
        jdbc.sql("select account_no, balance from account where account_no in (:accountNos)")
                .param("accountNos", accountNos(accounts))
                .query(row -> {
                    balances.put(row.getString("account_no"), row.getLong("balance"));
                });
        return accounts.stream().map(account -> balances.get(account.accountNo())).toList();
    }

    long lastTransactionId() {
        return jdbc.sql("select coalesce(max(id), 0) from ledger_transaction").query(Long.class).single();
    }

    /** 그 뒤로 시연용 계좌끼리 주고받은 송금 수 */
    int countTransfers(List<SimulationAccount> accounts, long afterTransactionId) {
        return jdbc.sql("""
                select count(*) from ledger_transaction t
                join account f on f.id = t.from_account_id
                join account r on r.id = t.to_account_id
                where t.id > :after and t.type = 'TRANSFER'
                  and f.account_no in (:accountNos) and r.account_no in (:accountNos)""")
                .param("after", afterTransactionId)
                .param("accountNos", accountNos(accounts))
                .query(Integer.class).single();
    }

    private static List<String> accountNos(List<SimulationAccount> accounts) {
        return accounts.stream().map(SimulationAccount::accountNo).toList();
    }
}
