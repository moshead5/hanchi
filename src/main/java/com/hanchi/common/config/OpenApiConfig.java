package com.hanchi.common.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "한치 송금·정산 API",
        version = "v1",
        description = "가상 머니를 쓰는 학습용 프로젝트입니다. 실제 금융 서비스가 아닙니다."))
@SecurityScheme(
        name = OpenApiConfig.BEARER, type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@SecurityScheme(
        name = OpenApiConfig.MERCHANT, type = SecuritySchemeType.HTTP, scheme = "bearer",
        description = "관리자가 가맹점을 등록할 때 받은 비밀 키")
public class OpenApiConfig {

    public static final String BEARER = "bearerAuth";
    public static final String MERCHANT = "merchantKey";
}
