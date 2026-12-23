package com.hanchi.auth;

import com.hanchi.common.db.LockRetry;
import com.hanchi.common.error.BusinessException;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.member.Member;
import com.hanchi.member.MemberRepository;
import com.hanchi.member.MemberService;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final int REFRESH_TOKEN_BYTES = 32;

    private final MemberRepository memberRepository;
    private final MemberService memberService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AccessTokenIssuer accessTokenIssuer;
    private final PasswordEncoder passwordEncoder;
    private final LockRetry lockRetry;
    private final JwtProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final String dummyHash;

    public AuthService(MemberRepository memberRepository, MemberService memberService,
            RefreshTokenRepository refreshTokenRepository, AccessTokenIssuer accessTokenIssuer,
            PasswordEncoder passwordEncoder, LockRetry lockRetry, JwtProperties properties, Clock clock) {
        this.memberRepository = memberRepository;
        this.memberService = memberService;
        this.refreshTokenRepository = refreshTokenRepository;
        this.accessTokenIssuer = accessTokenIssuer;
        this.passwordEncoder = passwordEncoder;
        this.lockRetry = lockRetry;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("dummy-password");
    }

    /** BCrypt 계산 동안 DB 커넥션을 잡지 않도록 메서드 전체를 트랜잭션으로 묶지 않는다. */
    public TokenResponse login(LoginRequest request) {
        Member member = memberRepository.findByEmail(Member.normalizeEmail(request.email())).orElse(null);
        // 없는 이메일도 같은 시간이 걸리게 해서 응답 시간으로 가입 여부를 알 수 없게 한다.
        String hash = member == null ? dummyHash : member.getPasswordHash();
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (member == null || !matches) {
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        if (member.isLocked()) {
            throw new BusinessException(ErrorCode.MEMBER_LOCKED);
        }
        return issueTokens(member);
    }

    /**
     * 기존 토큰을 폐기하고 새 토큰을 발급한다. 이미 폐기된 토큰이 들어오면 탈취로 보고 그 회원의 토큰을 모두 폐기한다.
     * 이때 예외를 던지면서도 폐기 결과는 커밋해야 하므로 BusinessException에는 롤백하지 않는다.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse refresh(String rawToken) {
        LocalDateTime now = LocalDateTime.now(clock);
        String tokenHash = RefreshToken.hash(rawToken);
        boolean revokedNow = refreshTokenRepository.revokeIfActive(tokenHash, now) == 1;

        RefreshToken token = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BusinessException(ErrorCode.TOKEN_INVALID));
        if (!revokedNow) {
            if (token.isRevoked()) {
                int count = refreshTokenRepository.revokeAll(token.getMemberId(), now);
                log.warn("폐기된 Refresh Token 재사용 감지. memberId={}, 추가로 폐기한 토큰={}", token.getMemberId(), count);
            }
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }

        Member member = memberRepository.findById(token.getMemberId()).orElseThrow();
        if (member.isLocked()) {
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }
        return issueTokens(member);
    }

    /** 이미 폐기됐거나 본인 것이 아닌 토큰이어도 같은 응답을 준다. */
    @Transactional
    public void logout(Long memberId, String rawToken) {
        refreshTokenRepository.revokeOwned(RefreshToken.hash(rawToken), memberId, LocalDateTime.now(clock));
    }

    /**
     * 비밀번호를 바꾸고 모든 기기의 로그인을 푼 뒤, 요청한 기기가 쓸 토큰을 새로 발급한다.
     * 재발급과 같은 순서(토큰, 회원)로 락을 잡는다.
     */
    public TokenResponse changePassword(Long memberId, ChangePasswordRequest request) {
        memberService.requireActive(memberId);
        String verifiedHash = memberService.verifyPassword(memberId, request.currentPassword());
        if (request.currentPassword().equals(request.newPassword())) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "지금 비밀번호와 다른 비밀번호를 입력해 주세요.");
        }
        String newHash = passwordEncoder.encode(request.newPassword());
        return lockRetry.execute(() -> {
            refreshTokenRepository.deleteAll(memberId);
            Member member = memberRepository.findByIdForUpdate(memberId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
            member.requireActive();
            // 확인하는 사이 다른 요청이 비밀번호를 바꿨으면, 이 요청이 확인한 비밀번호는 더 이상 맞지 않는다.
            if (!member.getPasswordHash().equals(verifiedHash)) {
                throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
            }
            member.changePassword(newHash);
            return issueTokens(member);
        });
    }

    /** 회원을 잠글 때 쓴다. 이 호출은 영속성 컨텍스트를 비우므로 바꾼 엔티티를 먼저 flush해야 한다. */
    @Transactional
    public void revokeAllTokens(Long memberId) {
        refreshTokenRepository.revokeAll(memberId, LocalDateTime.now(clock));
    }

    private TokenResponse issueTokens(Member member) {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        random.nextBytes(bytes);
        String refreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime expiresAt = LocalDateTime.now(clock).plus(properties.refreshTokenTtl());
        refreshTokenRepository.save(new RefreshToken(member.getId(), refreshToken, expiresAt));
        return new TokenResponse(
                accessTokenIssuer.issue(member), refreshToken, properties.accessTokenTtl().toSeconds());
    }
}
