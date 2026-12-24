package com.hanchi.monitoring;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.OptionalDouble;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Prometheus에서 지금 값 하나를 읽는다. */
@Component
class Prometheus {

    /** 같은 서버 안에서 읽으므로 이보다 늦으면 멈춘 것으로 본다. */
    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final RestClient client;

    Prometheus(MonitoringProperties properties) {
        String url = properties.prometheusUrl();
        client = url == null || url.isBlank() ? null : RestClient.builder()
                .baseUrl(url)
                .requestFactory(requestFactory())
                .build();
    }

    boolean configured() {
        return client != null;
    }

    /**
     * 값이 없거나 계산할 수 없으면(NaN) 비어 있다.
     *
     * @throws RestClientException Prometheus에 연결하지 못했거나 오류를 받았을 때
     */
    OptionalDouble query(String expression) {
        Response response = client.get()
                .uri("/api/v1/query?query={expression}", expression)
                .retrieve()
                .body(Response.class);
        if (response == null || response.data() == null || response.data().result() == null) {
            throw new RestClientException("Prometheus의 응답을 읽을 수 없다");
        }
        if (response.data().result().isEmpty()) {
            return OptionalDouble.empty();
        }
        double value = Double.parseDouble(String.valueOf(response.data().result().getFirst().value().get(1)));
        return Double.isFinite(value) ? OptionalDouble.of(value) : OptionalDouble.empty();
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        factory.setReadTimeout(TIMEOUT);
        return factory;
    }

    record Response(Data data) {
    }

    record Data(List<Sample> result) {
    }

    /** value는 [시각, "값"] 두 칸이다. */
    record Sample(List<Object> value) {
    }
}
