package com.hanchi.demo;

import com.hanchi.account.AccountRepository;
import com.hanchi.account.AccountService;
import com.hanchi.common.config.PolicyProperties;
import com.hanchi.common.config.TimeConfig;
import com.hanchi.common.db.AccountGate;
import com.hanchi.common.db.LockRetry;
import com.hanchi.common.idempotency.IdempotencyService;
import com.hanchi.common.ratelimit.RateLimitProperties;
import com.hanchi.ledger.Ledger;
import com.hanchi.ledger.LedgerTransactionRepository;
import com.hanchi.member.MemberRepository;
import com.hanchi.member.MemberService;
import com.hanchi.member.SignUpRequest;
import com.hanchi.settlement.SettlementRepository;
import com.hanchi.transfer.ChargeRequest;
import com.hanchi.transfer.ChargeService;
import com.hanchi.transfer.TransferRequest;
import com.hanchi.transfer.TransferService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * DEMO_PASSWORD가 있으면 화면을 채울 테스트 회원과 지난 60일의 거래를 한 번만 만든다.
 * 잔액을 DB에 직접 넣으면 원장과 어긋나므로, 시계만 바꾼 실제 서비스로 가입, 개설, 충전, 송금을 한다.
 * 테스트 회원끼리만 거래하므로 다른 회원의 잔액과 내역은 바뀌지 않는다.
 */
@Component
class DemoDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    static final int DAYS = 60;
    static final List<String> NAMES = List.of(
            "김한치", "이바다", "박문어", "최가람", "정하늘", "강소라", "조은비", "윤도현", "장미래", "임산호", "한별", "오해솔");
    private static final List<String> MEMOS = List.of(
            "점심값", "커피", "회식비", "저녁값", "택시비", "생일 선물", "영화표", "장보기", "여행 경비", "책값", "모임 회비", "고마워요");

    private static final int FIRST_HOUR = 8;
    private static final int OPEN_HOURS = 14;
    /** 충전하고 보내는 데 쓰는 시간. 다음 거래와 순서가 뒤바뀌지 않게 간격을 둔다. */
    private static final int SLOT_MINUTES = 10;

    private final DemoDataProperties properties;
    private final MemberRepository memberRepository;
    private final SettlementRepository settlementRepository;
    private final MemberService memberService;
    private final AccountService accountService;
    private final ChargeService chargeService;
    private final TransferService transferService;
    private final TransactionTemplate transaction;
    private final PolicyProperties policy;
    private final Clock clock;
    private final DemoClock demoClock = new DemoClock();
    /** 켤 때마다 비슷한 데이터가 나오도록 시드를 고정한다. */
    private final Random random = new Random(20261223);

    private record DemoMember(Long id, List<String> accountNos) {
    }

    DemoDataInitializer(DemoDataProperties properties, MemberRepository memberRepository,
            PasswordEncoder passwordEncoder, AccountRepository accountRepository,
            LedgerTransactionRepository transactionRepository, Ledger ledger, IdempotencyService idempotency,
            AccountGate accountGate, LockRetry lockRetry, PolicyProperties policy, RateLimitProperties rateLimit,
            SettlementRepository settlementRepository, PlatformTransactionManager transactionManager, Clock clock) {
        this.properties = properties;
        this.memberRepository = memberRepository;
        this.settlementRepository = settlementRepository;
        this.memberService = new MemberService(memberRepository, passwordEncoder, lockRetry, rateLimit, demoClock);
        this.accountService = new AccountService(accountRepository, memberRepository, memberService,
                transactionRepository, lockRetry, policy, demoClock);
        this.chargeService = new ChargeService(
                accountRepository, ledger, idempotency, accountGate, lockRetry, memberService, policy, demoClock);
        this.transferService = new TransferService(accountRepository, transactionRepository,
                ledger, idempotency, accountGate, lockRetry, memberService, policy, demoClock);
        this.transaction = new TransactionTemplate(transactionManager);
        this.policy = policy;
        this.clock = clock;
    }

    static String email(int number) {
        return "demo%02d@example.com".formatted(number);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isConfigured()) {
            return;
        }
        if (memberRepository.existsByEmail(email(1))) {
            log.info("{} 회원이 이미 있어 테스트 데이터를 만들지 않았습니다.", email(1));
            return;
        }
        if (settlementRepository.exists()) {
            log.warn("이미 정산한 날짜에는 거래를 추가할 수 없어 테스트 데이터를 만들지 않았습니다.");
            return;
        }
        // 중간에 실패하면 일부만 남지 않도록 한 트랜잭션으로 묶는다. 새로 만든 계좌만 잠그므로 다른 요청과 겹치지 않는다.
        int transfers = transaction.execute(status -> create());
        log.info("테스트 데이터를 만들었습니다. 회원={}, 송금={}", NAMES.size(), transfers);
    }

    /** 하루에 한 명씩 가입하고, 두 명이 모인 날부터 매일 몇 건씩 송금한다. */
    private int create() {
        LocalDateTime now = TimeConfig.now(clock);
        LocalDate firstDay = now.toLocalDate().minusDays(DAYS);
        List<DemoMember> members = new ArrayList<>();
        int transfers = 0;
        for (int day = 0; day <= DAYS; day++) {
            LocalDateTime opening = firstDay.plusDays(day).atTime(FIRST_HOUR, 0);
            if (day < NAMES.size()) {
                demoClock.moveTo(opening);
                members.add(join(day));
            }
            if (members.size() < 2) {
                continue;
            }
            for (LocalDateTime time : transferTimes(opening)) {
                if (time.plusMinutes(SLOT_MINUTES).isBefore(now)) {
                    transfer(members, time);
                    transfers++;
                }
            }
        }
        return transfers;
    }

    private DemoMember join(int index) {
        Long id = memberService.signUp(
                new SignUpRequest(email(index + 1), properties.password(), NAMES.get(index))).memberId();
        int accounts = index == 0 ? policy.maxAccountsPerMember() : index < 4 ? 2 : 1;
        return new DemoMember(id, IntStream.range(0, accounts)
                .mapToObj(i -> accountService.open(id).accountNo())
                .toList());
    }

    private List<LocalDateTime> transferTimes(LocalDateTime opening) {
        int slots = OPEN_HOURS * 60 / SLOT_MINUTES;
        // 가입 시각과 겹치지 않게 첫 칸은 비운다.
        return random.ints(1, slots).distinct().limit(3 + random.nextInt(5)).sorted()
                .mapToObj(slot -> opening.plusMinutes((long) slot * SLOT_MINUTES).plusSeconds(random.nextInt(60)))
                .toList();
    }

    /** 첫 회원의 화면이 가장 풍부하도록 거래의 40%는 첫 회원이 보낸다. */
    private void transfer(List<DemoMember> members, LocalDateTime time) {
        DemoMember from = random.nextInt(10) < 4 ? members.getFirst() : pick(members);
        DemoMember to;
        do {
            to = pick(members);
        } while (to == from);
        String fromAccountNo = pick(from.accountNos());
        long amount = random.nextBoolean() ? (1 + random.nextInt(30)) * 10_000L : (3 + random.nextInt(60)) * 1_000L;

        demoClock.moveTo(time);
        if (accountService.get(from.id(), fromAccountNo).balance() < amount) {
            chargeService.charge(from.id(), newKey(),
                    new ChargeRequest(fromAccountNo, (4 + random.nextInt(7)) * 100_000L));
            demoClock.moveTo(time.plusMinutes(1 + random.nextInt(8)));
        }
        transferService.transfer(from.id(), newKey(),
                new TransferRequest(fromAccountNo, pick(to.accountNos()), amount, pick(MEMOS)));
    }

    private <T> T pick(List<T> items) {
        return items.get(random.nextInt(items.size()));
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }
}
