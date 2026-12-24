package com.hanchi.demo;

import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.ratelimit.ClientIpResolver;
import com.hanchi.common.ratelimit.RateLimitProperties;
import com.hanchi.common.ratelimit.RateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.MEMBER)
@RestController
public class TrialController {

    public static final String PATH = "/api/v1/auth/trial";

    private final TrialService trialService;
    private final ClientIpResolver clientIpResolver;
    private final RateLimiter perIp;

    TrialController(TrialService trialService, ClientIpResolver clientIpResolver, RateLimitProperties rateLimit,
            Clock clock) {
        this.trialService = trialService;
        this.clientIpResolver = clientIpResolver;
        this.perIp = new RateLimiter(rateLimit.loginPerIp().limit(), rateLimit.loginPerIp().window(), clock);
    }

    @Operation(summary = "체험 시작",
            description = "가입하지 않고 테스트 회원으로 둘러본다. 회원 체험은 조회, 충전, 송금만 할 수 있다. "
                    + "관리자 체험은 조회만 할 수 있고 테스트 회원의 정보만 보인다. 1시간 뒤에 끝나며, 한 IP에서 분당 20번까지 받는다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.TRIAL_NOT_READY, ErrorCode.TOO_MANY_REQUESTS})
    @PostMapping(PATH)
    public TrialResponse start(@Valid @RequestBody TrialRequest request, HttpServletRequest httpRequest) {
        perIp.acquire(clientIpResolver.resolve(httpRequest));
        return trialService.start(request.role());
    }
}
