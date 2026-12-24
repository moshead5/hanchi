package com.hanchi.simulation;

import com.hanchi.common.config.OpenApiConfig;
import com.hanchi.common.docs.ApiErrors;
import com.hanchi.common.docs.ApiTags;
import com.hanchi.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 권한은 SecurityConfig가 /api/v1/admin 경로 전체에서 검사한다. */
@Tag(name = ApiTags.ADMIN)
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RestController
@RequestMapping("/api/v1/admin/transfer-simulation")
public class SimulationController {

    private final SimulationRunner runner;

    SimulationController(SimulationRunner runner) {
        this.runner = runner;
    }

    @Operation(summary = "동시 송금 시연 시작",
            description = "시연용 계좌 20개끼리 송금 1,000건을 실제로 보낸다. 다른 회원의 계좌는 쓰지 않는다. "
                    + "시작만 하고 바로 응답하며, 한 번에 하나만 실행할 수 있다.")
    @ApiErrors({ErrorCode.SIMULATION_RUNNING, ErrorCode.TEMPORARILY_BUSY})
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SimulationResponse start(@AuthenticationPrincipal Jwt jwt) {
        return runner.start(Long.valueOf(jwt.getSubject()));
    }

    @Operation(summary = "동시 송금 시연 결과",
            description = "마지막으로 실행한 시연의 진행 상황과 결과를 조회한다. 서버를 다시 켜면 결과가 사라진다.")
    @GetMapping
    public SimulationResponse status() {
        return runner.status();
    }
}
