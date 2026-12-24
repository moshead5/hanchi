package com.hanchi.admin;

import com.hanchi.auth.Trial;
import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.demo.DemoMembers;
import com.hanchi.ledger.EntryListResponse;
import com.hanchi.ledger.EntryService;
import com.hanchi.member.MemberStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 권한은 SecurityConfig가 /api/v1/admin 경로 전체에서 검사한다. */
@Tag(name = ApiTags.ADMIN)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AdminService adminService;
    private final EntryService entryService;
    private final DemoMembers demoMembers;

    AdminController(AdminService adminService, EntryService entryService, DemoMembers demoMembers) {
        this.demoMembers = demoMembers;
        this.adminService = adminService;
        this.entryService = entryService;
    }

    @Operation(summary = "회원 목록", description = "최근 가입한 순서로 나눠서 조회한다. 이름이나 이메일의 일부로 찾을 수 있다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @GetMapping("/members")
    public MemberListResponse members(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "이름이나 이메일에 들어 있는 글자. 없으면 전체")
            @RequestParam(defaultValue = "") String keyword,
            @Parameter(description = "이 상태인 회원만. 없으면 전체")
            @RequestParam(required = false) MemberStatus status,
            @Parameter(description = "이전 응답의 nextCursor. 없으면 최신부터")
            @RequestParam(required = false) Long cursor,
            @Parameter(description = "한 번에 받을 건수. 1~50")
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return adminService.listMembers(scope(jwt), keyword, status, cursor, size);
    }

    @Operation(summary = "회원 상세", description = "회원 정보와 모든 계좌를 조회한다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.MEMBER_NOT_FOUND})
    @GetMapping("/members/{memberId}")
    public MemberDetailResponse member(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "회원 ID") @PathVariable Long memberId) {
        return adminService.getMember(scope(jwt), memberId);
    }

    @Operation(summary = "회원 잠금·잠금 풀기",
            description = "잠그면 로그인, 충전, 송금, 계좌 만들기, 한도 변경을 바로 막는다. 이미 로그인한 기기도 토큰을 다시 받지 못한다. "
                    + "남이 보내는 돈은 받을 수 있으며, 이것까지 막으려면 계좌를 정지한다. 관리자는 잠글 수 없다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.MEMBER_NOT_FOUND, ErrorCode.ADMIN_NOT_LOCKABLE,
            ErrorCode.TEMPORARILY_BUSY})
    @PatchMapping("/members/{memberId}/status")
    public MemberDetailResponse changeMemberStatus(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "회원 ID") @PathVariable Long memberId,
            @Valid @RequestBody ChangeMemberStatusRequest request) {
        return adminService.changeMemberStatus(adminId(jwt), memberId, request);
    }

    @Operation(summary = "계좌 정지·정지 풀기", description = "정지한 계좌는 충전, 송금, 입금이 모두 막힌다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.TEMPORARILY_BUSY})
    @PatchMapping("/accounts/{accountNo}/status")
    public AccountStatusResponse changeAccountStatus(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "계좌번호 12자리") @PathVariable String accountNo,
            @Valid @RequestBody ChangeAccountStatusRequest request) {
        return adminService.changeAccountStatus(adminId(jwt), accountNo, request);
    }

    @Operation(summary = "회원 계좌의 거래 내역",
            description = "어느 회원의 계좌든 거래를 최신순으로 나눠서 조회한다. 취소할 송금을 찾을 때 쓴다. 상대방 이름은 가운데를 가린다.")
    @ApiErrors({ErrorCode.INVALID_REQUEST, ErrorCode.ACCOUNT_NOT_FOUND})
    @GetMapping("/accounts/{accountNo}/entries")
    public EntryListResponse accountEntries(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "계좌번호 12자리") @PathVariable String accountNo,
            @Parameter(description = "이전 응답의 nextCursor. 없으면 최신부터")
            @RequestParam(required = false) Long cursor,
            @Parameter(description = "한 번에 받을 건수. 1~50")
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        adminService.requireVisibleAccount(scope(jwt), accountNo);
        return entryService.listForAdmin(accountNo, cursor, size);
    }

    @Operation(summary = "관리 기록", description = "관리자가 회원과 계좌의 상태를 바꾸거나 송금을 취소하고, 정산을 실행하거나 안 맞는 것을 처리한 기록을 최신순으로 나눠서 조회한다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @GetMapping("/audit-logs")
    public AuditLogListResponse auditLogs(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "이 회원과 그 계좌의 기록만. 이 회원이 보낸 송금을 취소한 기록도 나온다. 없으면 전체")
            @RequestParam(required = false) Long memberId,
            @Parameter(description = "이전 응답의 nextCursor. 없으면 최신부터")
            @RequestParam(required = false) Long cursor,
            @Parameter(description = "한 번에 받을 건수. 1~50")
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return adminService.listAuditLogs(scope(jwt), memberId, cursor, size);
    }

    private Scope scope(Jwt jwt) {
        return Trial.is(jwt) ? Scope.trial(demoMembers.ids()) : Scope.EVERYONE;
    }

    private static Long adminId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
