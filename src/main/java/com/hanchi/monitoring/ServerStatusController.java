package com.hanchi.monitoring;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 권한은 SecurityConfig가 /api/v1/admin 경로 전체에서 검사한다. */
@Tag(name = ApiTags.ADMIN)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
public class ServerStatusController {

    static final String PATH = "/api/v1/admin/server-status";

    private final ServerStatusService service;

    ServerStatusController(ServerStatusService service) {
        this.service = service;
    }

    @Operation(summary = "서버 상태",
            description = "앱과 DB가 정상인지, 요청 수, 응답 시간, 오류 수, 디스크 사용량을 조회한다. "
                    + "모니터링이 꺼져 있으면 traffic과 disk가 null이다.")
    @GetMapping(PATH)
    public ServerStatusResponse status() {
        return service.check();
    }

    @Operation(summary = "서버 상태 기록",
            description = "그래프에 쓸 시간별 요청 수, 응답 시간, CPU와 메모리 사용률을 조회한다. "
                    + "모니터링이 꺼져 있으면 목록이 모두 비어 있다.")
    @ApiErrors(ErrorCode.INVALID_REQUEST)
    @GetMapping(PATH + "/history")
    public ServerHistoryResponse history(
            @Parameter(description = "지금부터 몇 시간 전까지 볼지. 1~168")
            @RequestParam(defaultValue = "1") @Min(1) @Max(168) int hours) {
        return service.history(hours);
    }
}
