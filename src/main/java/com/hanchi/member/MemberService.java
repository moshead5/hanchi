package com.hanchi.member;

import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.ratelimit.RateLimitProperties;
import com.hanchi.common.ratelimit.RateLimiter;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiter passwordCheckLimiter;
    private final LockRetry lockRetry;
    private final Clock clock;

    public MemberService(MemberRepository memberRepository, PasswordEncoder passwordEncoder, LockRetry lockRetry,
            RateLimitProperties rateLimit, Clock clock) {
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordCheckLimiter =
                new RateLimiter(rateLimit.passwordCheck().limit(), rateLimit.passwordCheck().window(), clock);
        this.lockRetry = lockRetry;
        this.clock = clock;
    }

    public MyInfoResponse getMyInfo(Long memberId) {
        return memberRepository.findById(memberId)
                .map(MyInfoResponse::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }

    /** 저장할 때 모든 컬럼을 쓰므로, 동시에 바뀐 비밀번호나 잠금을 되돌리지 않도록 회원 행을 잠그고 읽는다. */
    public MyInfoResponse changeMyInfo(Long memberId, ChangeMyInfoRequest request) {
        return lockRetry.execute(() -> {
            Member member = memberRepository.findByIdForUpdate(memberId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
            member.requireActive();
            member.changeName(request.name());
            return MyInfoResponse.from(member);
        });
    }

    /** 잠그기 전에 발급한 Access Token은 만료될 때까지 살아 있으므로, 돈이나 설정을 바꾸기 전에 DB의 상태를 확인한다. */
    public void requireActive(Long memberId) {
        MemberStatus status = memberRepository.findStatus(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        if (status == MemberStatus.LOCKED) {
            throw new BusinessException(ErrorCode.MEMBER_LOCKED);
        }
    }

    /**
     * 로그인한 회원이 민감한 설정을 바꿀 때 본인인지 다시 확인한다.
     * 틀린 횟수는 설정마다 따로 세지 않고 회원별로 합쳐서 센다. BCrypt 계산 동안 락을 잡지 않도록 트랜잭션 밖에서 부른다.
     *
     * @return 확인한 비밀번호의 해시. 확인한 뒤 비밀번호가 바뀌었는지 비교할 때 쓴다.
     */
    public String verifyPassword(Long memberId, String rawPassword) {
        passwordCheckLimiter.acquire(memberId);
        String passwordHash = memberRepository.findById(memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED))
                .getPasswordHash();
        if (!passwordEncoder.matches(rawPassword, passwordHash)) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }
        passwordCheckLimiter.reset(memberId);
        return passwordHash;
    }

    /** BCrypt 계산 동안 DB 커넥션을 잡지 않도록 메서드 전체를 트랜잭션으로 묶지 않는다. */
    public SignUpResponse signUp(SignUpRequest request) {
        if (memberRepository.existsByEmail(Member.normalizeEmail(request.email()))) {
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }
        Member member = Member.signUp(
                request.email(), passwordEncoder.encode(request.password()), request.name(), LocalDateTime.now(clock));
        try {
            return SignUpResponse.from(memberRepository.saveAndFlush(member));
        } catch (DataIntegrityViolationException e) {
            // 위 검사를 동시에 통과한 요청은 유니크 제약이 막는다.
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }
    }
}
