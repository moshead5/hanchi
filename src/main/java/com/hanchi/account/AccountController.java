package com.hanchi.account;

import com.hanchi.auth.Trial;
import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.ratelimit.ClientIpResolver;
import com.hanchi.ledger.EntryListResponse;
import com.hanchi.ledger.EntryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.ACCOUNT)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accountService;
    private final EntryService entryService;
    private final ClientIpResolver clientIpResolver;

    public AccountController(AccountService accountService, EntryService entryService,
            ClientIpResolver clientIpResolver) {
        this.clientIpResolver = clientIpResolver;
        this.accountService = accountService;
        this.entryService = entryService;
    }

    @Operation(summary = "계좌 만들기",
            description = "회원당 최대 3개. 잔액 0원, 1일 송금 한도 3,000,000원으로 시작한다.")
    @ApiErrors({ErrorCode.MEMBER_LOCKED, ErrorCode.ACCOUNT_LIMIT_EXCEEDED})
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse open(@AuthenticationPrincipal Jwt jwt) {
        return accountService.open(memberId(jwt));
    }

    @Operation(summary = "내 계좌 목록", description = "내 계좌를 먼저 만든 순서로 조회한다.")
    @GetMapping
    public AccountListResponse list(@AuthenticationPrincipal Jwt jwt) {
        return accountService.list(memberId(jwt));
    }

    @Operation(summary = "계좌 상세", description = "본인 계좌만 조회할 수 있다. 오늘 남은 한도를 함께 준다.")
    @ApiErrors(ErrorCode.ACCOUNT_NOT_FOUND)
    @GetMapping("/{accountNo}")
    public AccountDetailResponse get(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "본인 계좌번호 12자리") @PathVariable String accountNo) {
        return accountService.get(memberId(jwt), accountNo);
    }

    @Operation(summary = "1일 송금 한도 변경",
            description = "계좌 주인이 직접 바꾼다. 지금 한도보다 올릴 때는 비밀번호를 다시 확인한다. 바로 적용되며, "
                    + "오늘 이미 보낸 금액도 새 한도에 포함한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.PASSWORD_MISMATCH, ErrorCode.MEMBER_LOCKED,
            ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.TOO_MANY_REQUESTS, ErrorCode.TEMPORARILY_BUSY})
    @PatchMapping("/{accountNo}/daily-limit")
    public AccountDetailResponse changeDailyLimit(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "본인 계좌번호 12자리") @PathVariable String accountNo,
            @Valid @RequestBody ChangeDailyLimitRequest request) {
        return accountService.changeDailyLimit(memberId(jwt), accountNo, request);
    }

    @Operation(summary = "거래 내역", description = "거래 장부를 최신순으로 나눠서 조회한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.ACCOUNT_NOT_FOUND})
    @GetMapping("/{accountNo}/entries")
    public EntryListResponse entries(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "본인 계좌번호 12자리") @PathVariable String accountNo,
            @Parameter(description = "이전 응답의 nextCursor. 없으면 최신부터")
            @RequestParam(required = false) Long cursor,
            @Parameter(description = "한 번에 받을 건수. 1~50")
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return entryService.list(memberId(jwt), accountNo, cursor, size);
    }

    @Operation(summary = "받는 사람 확인",
            description = "송금 전에 받는 사람을 확인한다. 이름은 가리고, 회원당 분당 20회로 제한한다.")
    @ApiErrors({ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.TOO_MANY_REQUESTS})
    @GetMapping("/{accountNo}/holder")
    public HolderResponse holder(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "받는 계좌번호 12자리") @PathVariable String accountNo, HttpServletRequest request) {
        // 체험 회원은 여러 사람이 함께 쓰므로, 한 사람이 횟수를 다 써서 다른 사람까지 막지 않게 접속자별로 센다.
        Object caller = Trial.is(jwt) ? clientIpResolver.resolve(request) : memberId(jwt);
        return accountService.findHolder(caller, accountNo);
    }

    private static Long memberId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
