package com.hanchi.payment;

import com.hanchi.common.error.ErrorCode;
import com.hanchi.common.error.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/** 결제 API는 회원의 토큰을 받지 않는다. 회원 쪽 설정보다 먼저 적용해, 로그인한 회원이 결제를 조회할 수 없게 한다. */
@Configuration
class PaymentSecurityConfig {

    private static final String BEARER = "Bearer ";

    @Bean
    @Order(1)
    SecurityFilterChain paymentSecurityFilterChain(HttpSecurity http, MerchantService merchantService,
            JsonMapper jsonMapper) throws Exception {
        return http
                .securityMatcher("/api/v1/payments/**", "/api/v1/refunds/**", "/api/v1/merchant-logins")
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .addFilterBefore(new MerchantKeyFilter(merchantService), AuthorizationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint(
                        (request, response, exception) -> unauthorized(response, jsonMapper)))
                .build();
    }

    private static void unauthorized(HttpServletResponse response, JsonMapper jsonMapper) throws IOException {
        ErrorCode code = ErrorCode.MERCHANT_KEY_INVALID;
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        jsonMapper.writeValue(response.getWriter(), ErrorResponse.of(code));
    }

    private static final class MerchantKeyFilter extends OncePerRequestFilter {

        private final MerchantService merchantService;

        private MerchantKeyFilter(MerchantService merchantService) {
            this.merchantService = merchantService;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String header = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (header != null && header.startsWith(BEARER)) {
                merchantService.authenticate(header.substring(BEARER.length()))
                        .ifPresent(MerchantKeyFilter::authenticate);
            }
            chain.doFilter(request, response);
        }

        private static void authenticate(MerchantPrincipal merchant) {
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(merchant, null, List.of()));
            SecurityContextHolder.setContext(context);
        }
    }
}
