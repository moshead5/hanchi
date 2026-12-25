package com.hanchi.common.config;

import com.hanchi.auth.JwtProperties;
import com.hanchi.auth.Trial;
import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.error.ErrorResponse;
import com.hanchi.demo.TrialController;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class SecurityConfig {

    /** 체험 관리자가 볼 수 있는 것. 테스트 회원의 비밀번호를 주는 demo-member는 넣으면 안 된다. */
    private static final String[] TRIAL_ADMIN_READS = {
            "/api/v1/admin/members", "/api/v1/admin/members/*", "/api/v1/admin/accounts/*/entries",
            "/api/v1/admin/audit-logs", "/api/v1/admin/settlements", "/api/v1/admin/settlements/*",
            "/api/v1/admin/transfer-simulation", "/api/v1/admin/server-status", "/api/v1/admin/server-status/history",
            "/v3/api-docs"};
    /** 체험 회원이 할 수 있는 변경. 다음 사람이 못 쓰게 되는 일은 넣지 않는다. */
    private static final String[] TRIAL_MEMBER_WRITES = {
            "/api/v1/charges", "/api/v1/transfers", "/api/v1/notifications/read",
            "/api/v1/accounts/*/card", "/api/v1/accounts/*/train-login"};

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonMapper jsonMapper,
            @Value("${hanchi.docs.public}") boolean docsPublic,
            @Value("${management.server.port:}") Integer managementPort) throws Exception {
        AuthenticationEntryPoint unauthorized =
                (request, response, e) -> write(response, jsonMapper, ErrorCode.UNAUTHORIZED);
        AccessDeniedHandler forbidden =
                (request, response, e) -> write(response, jsonMapper,
                        request.isUserInRole(Trial.MEMBER) || request.isUserInRole(Trial.ADMIN)
                                ? ErrorCode.TRIAL_NOT_ALLOWED : ErrorCode.FORBIDDEN);

        return http
                // 인증 정보를 쿠키가 아닌 Authorization 헤더로만 받으므로 CSRF 대상이 아니다.
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    if (docsPublic) {
                        auth.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll();
                    }
                    auth.requestMatchers(HttpMethod.POST,
                                "/api/v1/members", "/api/v1/auth/login", "/api/v1/auth/refresh",
                                TrialController.PATH).permitAll()
                        .requestMatchers("/actuator/health/**").permitAll()
                        // 측정값은 따로 연 관리 포트로 들어온 요청에만 준다. 서비스 포트에서는 관리자도 볼 수 없다.
                        .requestMatchers("/actuator/**").access((authentication, context) ->
                                new AuthorizationDecision(managementPort != null
                                        && context.getRequest().getLocalPort() == managementPort))
                        // 체험은 누구나 할 수 있으므로 막을 것이 아니라 허용할 것을 적는다. 새 API는 적기 전까지 막힌다.
                        .requestMatchers(HttpMethod.GET, TRIAL_ADMIN_READS).hasAnyRole("ADMIN", Trial.ADMIN)
                        .requestMatchers("/api/v1/admin/**", "/v3/api-docs/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, TRIAL_MEMBER_WRITES).access(notTrialAdmin())
                        .requestMatchers(HttpMethod.GET).authenticated()
                        .anyRequest().access(notTrial());
                })
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    JwtEncoder jwtEncoder(JwtProperties properties) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(properties.secretKey()));
    }

    @Bean
    JwtDecoder jwtDecoder(JwtProperties properties) {
        return NimbusJwtDecoder.withSecretKey(properties.secretKey()).macAlgorithm(MacAlgorithm.HS256).build();
    }

    private static AuthorizationManager<RequestAuthorizationContext> notTrial() {
        return AuthorizationManagers.allOf(AuthenticatedAuthorizationManager.authenticated(),
                AuthorizationManagers.not(AuthorityAuthorizationManager.hasAnyRole(Trial.MEMBER, Trial.ADMIN)));
    }

    private static AuthorizationManager<RequestAuthorizationContext> notTrialAdmin() {
        return AuthorizationManagers.allOf(AuthenticatedAuthorizationManager.authenticated(),
                AuthorizationManagers.not(AuthorityAuthorizationManager.hasRole(Trial.ADMIN)));
    }

    private static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    private static void write(HttpServletResponse response, JsonMapper jsonMapper, ErrorCode code)
            throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        jsonMapper.writeValue(response.getWriter(), ErrorResponse.of(code));
    }
}
