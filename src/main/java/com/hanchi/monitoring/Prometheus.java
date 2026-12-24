package com.hanchi.monitoring;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Prometheus에서 지금 값 하나나 시간별 값을 읽는다. */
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
        List<Series> result = get("/api/v1/query?query={expression}", expression);
        Double value = result.isEmpty() ? null : number(result.getFirst().value());
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value);
    }

    /**
     * start부터 step 간격으로 count개를 읽는다. 값이 없는 때는 null이다.
     *
     * @throws RestClientException Prometheus에 연결하지 못했거나 오류를 받았을 때
     */
    List<Double> queryRange(String expression, Instant start, Duration step, int count) {
        long first = start.getEpochSecond();
        long seconds = step.toSeconds();
        List<Series> result = get("/api/v1/query_range?query={expression}&start={start}&end={end}&step={step}",
                expression, first, first + seconds * (count - 1), seconds);
        Double[] values = new Double[count];
        if (!result.isEmpty()) {
            for (List<Object> sample : result.getFirst().values()) {
                long time = Math.round(Double.parseDouble(String.valueOf(sample.getFirst())));
                values[Math.toIntExact((time - first) / seconds)] = number(sample);
            }
        }
        return Arrays.asList(values);
    }

    private List<Series> get(String uri, Object... variables) {
        Response response = client.get().uri(uri, variables).retrieve().body(Response.class);
        if (response == null || response.data() == null || response.data().result() == null) {
            throw new RestClientException("Prometheus의 응답을 읽을 수 없다");
        }
        return response.data().result();
    }

    /** NaN처럼 계산할 수 없는 값은 null로 바꾼다. */
    private static Double number(List<Object> sample) {
        double value = Double.parseDouble(String.valueOf(sample.get(1)));
        return Double.isFinite(value) ? value : null;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        factory.setReadTimeout(TIMEOUT);
        return factory;
    }

    record Response(Data data) {
    }

    record Data(List<Series> result) {
    }

    /** 값 하나는 [시각, "값"] 두 칸이다. query는 value에, query_range는 values에 담아 준다. */
    record Series(List<Object> value, List<List<Object>> values) {
    }
}
