package com.hanchi.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.hanchi.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.TestSocketUtils;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ManagementPortTest extends IntegrationTest {

    private static final int MANAGEMENT_PORT = TestSocketUtils.findAvailableTcpPort();

    @LocalServerPort
    int servicePort;

    @DynamicPropertySource
    static void managementPort(DynamicPropertyRegistry registry) {
        registry.add("management.server.port", () -> MANAGEMENT_PORT);
    }

    @Test
    @DisplayName("관리 포트에서만 로그인 없이 측정값을 볼 수 있다")
    void onlyOnManagementPort() throws Exception {
        assertThat(get(servicePort, "/actuator/prometheus").statusCode()).isEqualTo(401);
        // 응답 시간 측정값은 요청을 처리한 뒤에 생긴다. 바로 위의 요청이 첫 측정값이다.
        HttpResponse<String> metrics = get(MANAGEMENT_PORT, "/actuator/prometheus");
        assertThat(metrics.statusCode()).isEqualTo(200);
        assertThat(metrics.body()).contains("hikaricp_connections_active", "http_server_requests_seconds_bucket");
        assertThat(get(MANAGEMENT_PORT, "/api/v1/accounts").statusCode()).isNotEqualTo(200);
    }

    private static HttpResponse<String> get(int port, String path) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }
}
