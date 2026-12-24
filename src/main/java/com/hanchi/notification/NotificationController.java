package com.hanchi.notification;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.NOTIFICATION)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping(NotificationController.PATH)
public class NotificationController {

    static final String PATH = "/api/v1/notifications";
    /** 회원 화면이 10초마다 부른다. */
    public static final String UNREAD_PATH = PATH + "/unread";

    private final NotificationService service;

    NotificationController(NotificationService service) {
        this.service = service;
    }

    @Operation(summary = "내 알림", description = "돈을 받거나 송금이 취소되면 생긴다. 최신순으로 나눠서 조회한다. "
            + "조회만으로는 읽음이 되지 않는다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @GetMapping
    public NotificationListResponse list(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "이전 응답의 nextCursor. 없으면 최신부터")
            @RequestParam(required = false) Long cursor,
            @Parameter(description = "한 번에 받을 건수. 1~50")
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return service.list(memberId(jwt), cursor, size);
    }

    @Operation(summary = "안 읽은 알림 수", description = "새 알림이 왔는지 확인한다. 회원 화면이 10초마다 부른다.")
    @GetMapping("/unread")
    public UnreadResponse unread(@AuthenticationPrincipal Jwt jwt) {
        return service.unread(memberId(jwt));
    }

    @Operation(summary = "알림 읽음", description = "화면에 보여준 알림을 읽음으로 바꾼다. 이미 읽었거나 내 것이 아닌 알림은 무시한다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody MarkReadRequest request) {
        service.markRead(memberId(jwt), request.notificationIds());
    }

    private static Long memberId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
