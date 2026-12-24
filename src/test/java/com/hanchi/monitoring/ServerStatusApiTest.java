package com.hanchi.monitoring;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hanchi.IntegrationTest;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Prometheus 대신 정해 둔 값을 주는 서버를 띄운다. 값을 정하지 않은 식에는 빈 결과를 준다. */
class ServerStatusApiTest extends IntegrationTest {

    private static final Map<String, String> VALUES = new ConcurrentHashMap<>();
    private static final HttpServer SERVER = startServer();
    private static volatile int responseStatus;

    @DynamicPropertySource
    static void prometheusUrl(DynamicPropertyRegistry registry) {
        registry.add("hanchi.monitoring.prometheus-url",
                () -> "http://localhost:" + SERVER.getAddress().getPort());
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }

    @BeforeEach
    void reset() {
        responseStatus = 200;
        VALUES.clear();
        VALUES.put(ServerStatusService.APP_SCRAPED, "1");
        VALUES.put(ServerStatusService.REQUESTS_PER_MINUTE, "42.5");
        VALUES.put(ServerStatusService.RESPONSE_TIME, "0.0384");
        VALUES.put(ServerStatusService.ERRORS, "2.0007");
        VALUES.put(ServerStatusService.REJECTED, "3");
        VALUES.put(ServerStatusService.DISK_TOTAL, "5.0e+11");
        VALUES.put(ServerStatusService.DISK_AVAILABLE, "3.5e+11");
    }

    @Test
    @DisplayName("서버 상태는 관리자만 볼 수 있다")
    void adminOnly() throws Exception {
        mvc.perform(get(ServerStatusController.PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(ServerStatusController.PATH)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DB 상태와 Prometheus에서 읽은 값을 준다")
    void allValues() throws Exception {
        check().andExpect(jsonPath("$.databaseUp").value(true))
                .andExpect(jsonPath("$.startedAt").isNotEmpty())
                .andExpect(jsonPath("$.traffic.requestsPerMinute").value(42.5))
                .andExpect(jsonPath("$.traffic.responseTimeMs").value(38))
                .andExpect(jsonPath("$.traffic.errors").value(2))
                .andExpect(jsonPath("$.traffic.rejected").value(3))
                .andExpect(jsonPath("$.disk.totalBytes").value(500_000_000_000L))
                .andExpect(jsonPath("$.disk.usedBytes").value(150_000_000_000L));
    }

    @Test
    @DisplayName("최근에 요청이 없으면 응답 시간만 비운다")
    void noRequests() throws Exception {
        VALUES.put(ServerStatusService.REQUESTS_PER_MINUTE, "0");
        VALUES.put(ServerStatusService.RESPONSE_TIME, "NaN");
        check().andExpect(jsonPath("$.traffic.requestsPerMinute").value(0.0))
                .andExpect(jsonPath("$.traffic.responseTimeMs").value(nullValue()));
    }

    @Test
    @DisplayName("앱의 측정값이 들어오지 않으면 오류 0건으로 보여주지 않는다")
    void appNotScraped() throws Exception {
        VALUES.put(ServerStatusService.APP_SCRAPED, "0");
        check().andExpect(jsonPath("$.traffic").value(nullValue()))
                .andExpect(jsonPath("$.disk.totalBytes").value(500_000_000_000L));
    }

    @Test
    @DisplayName("모니터링이 멈춰도 앱과 DB의 상태는 보여준다")
    void prometheusDown() throws Exception {
        responseStatus = 503;
        check().andExpect(jsonPath("$.databaseUp").value(true))
                .andExpect(jsonPath("$.traffic").value(nullValue()))
                .andExpect(jsonPath("$.disk").value(nullValue()));
    }

    private ResultActions check() throws Exception {
        return mvc.perform(get(ServerStatusController.PATH)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    private static HttpServer startServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/v1/query", exchange -> {
                String query = URLDecoder.decode(
                        exchange.getRequestURI().getRawQuery().substring("query=".length()), StandardCharsets.UTF_8);
                String value = VALUES.get(query);
                String result = value == null ? "" : "{\"metric\":{},\"value\":[1798102800.123,\"" + value + "\"]}";
                byte[] body = ("{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":["
                        + result + "]}}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(responseStatus, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
