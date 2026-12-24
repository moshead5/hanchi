package com.hanchi.monitoring;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.monitoring.ServerStatusResponse.Disk;
import com.hanchi.monitoring.ServerStatusResponse.Traffic;
import com.hanchi.notification.NotificationController;
import java.lang.management.ManagementFactory;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.OptionalDouble;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

/**
 * 관리자 화면에 보여줄 서버 상태를 모은다. DB는 직접 확인하고, 나머지는 Prometheus에서 읽는다.
 * 어느 쪽이 멈춰도 나머지는 보여준다. 자세한 그래프는 Grafana에서 본다. (docs/monitoring.md)
 */
@Service
class ServerStatusService {

    private static final Logger log = LoggerFactory.getLogger(ServerStatusService.class);

    /** 화면이 스스로 되풀이해 보내는 요청을 세면, 사람이 아무것도 하지 않아도 0이 되지 않는다. */
    private static final String REQUESTS = "uri=~\"/api/.*\",uri!~\"" + ServerStatusController.PATH + ".*\",uri!=\""
            + NotificationController.UNREAD_PATH + "\"";

    static final String APP_SCRAPED = "up{job=\"hanchi\"}";
    static final String REQUESTS_PER_MINUTE = requestsPerMinute(300);
    static final String RESPONSE_TIME = responseTime(300);
    static final String ERRORS = countInDay("uri=~\"/api/.*\",status=~\"5..\",status!=\"503\"");
    static final String REJECTED = countInDay("uri=~\"/api/.*\",status=\"503\"");
    static final String DISK_TOTAL = "node_filesystem_size_bytes{mountpoint=\"/\"}";
    static final String DISK_AVAILABLE = "node_filesystem_avail_bytes{mountpoint=\"/\"}";

    static final String MEMORY_PERCENT =
            "100 * (1 - node_memory_MemAvailable_bytes / node_memory_MemTotal_bytes)";

    /** 그래프 하나의 점 수. 기간이 길면 점 사이의 간격을 늘린다. */
    static final int POINTS = 121;

    private final DataSource dataSource;
    private final Prometheus prometheus;
    private final Clock clock;

    ServerStatusService(DataSource dataSource, Prometheus prometheus, Clock clock) {
        this.dataSource = dataSource;
        this.prometheus = prometheus;
        this.clock = clock;
    }

    ServerStatusResponse check() {
        boolean databaseUp = databaseUp();
        Traffic traffic = null;
        Disk disk = null;
        if (prometheus.configured()) {
            try {
                disk = disk();
                traffic = traffic();
            } catch (RestClientException e) {
                log.warn("Prometheus에서 서버 상태를 읽지 못했다: {}", e.getMessage());
            }
        }
        return new ServerStatusResponse(TimeConfig.toOffset(TimeConfig.now(clock)), startedAt(), databaseUp,
                traffic, disk);
    }

    ServerHistoryResponse history(int hours) {
        long step = hours * 3600L / (POINTS - 1);
        // 새로 불러올 때마다 점의 위치가 달라져 그래프가 흔들리지 않게 간격에 맞춘다.
        Instant end = Instant.ofEpochSecond(clock.instant().getEpochSecond() / step * step);
        Instant start = end.minusSeconds(step * (POINTS - 1));
        OffsetDateTime from = start.atZone(TimeConfig.KST).toOffsetDateTime();
        if (prometheus.configured()) {
            try {
                // 점 사이에 있던 요청을 빠뜨리지 않게, 적어도 간격만큼의 평균을 낸다.
                long window = Math.max(300, step);
                Duration interval = Duration.ofSeconds(step);
                return new ServerHistoryResponse(from, step,
                        prometheus.queryRange(requestsPerMinute(window), start, interval, POINTS),
                        prometheus.queryRange("1000 * " + responseTime(window), start, interval, POINTS),
                        prometheus.queryRange(cpuPercent(window), start, interval, POINTS),
                        prometheus.queryRange(MEMORY_PERCENT, start, interval, POINTS));
            } catch (RestClientException e) {
                log.warn("Prometheus에서 서버 상태 기록을 읽지 못했다: {}", e.getMessage());
            }
        }
        return new ServerHistoryResponse(from, step, List.of(), List.of(), List.of(), List.of());
    }

    private boolean databaseUp() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(2);
        } catch (SQLException e) {
            log.warn("DB에 연결하지 못했다: {}", e.getMessage());
            return false;
        }
    }

    private Traffic traffic() {
        // 앱의 측정값이 들어오지 않을 때 요청과 오류가 0건인 것처럼 보이지 않게 한다.
        if (prometheus.query(APP_SCRAPED).orElse(0) != 1) {
            return null;
        }
        OptionalDouble seconds = prometheus.query(RESPONSE_TIME);
        return new Traffic(
                prometheus.query(REQUESTS_PER_MINUTE).orElse(0),
                seconds.isPresent() ? Math.round(seconds.getAsDouble() * 1000) : null,
                Math.round(prometheus.query(ERRORS).orElse(0)),
                Math.round(prometheus.query(REJECTED).orElse(0)));
    }

    private Disk disk() {
        OptionalDouble total = prometheus.query(DISK_TOTAL);
        OptionalDouble available = prometheus.query(DISK_AVAILABLE);
        if (total.isEmpty() || available.isEmpty()) {
            return null;
        }
        return new Disk((long) total.getAsDouble(), (long) (total.getAsDouble() - available.getAsDouble()));
    }

    private static OffsetDateTime startedAt() {
        return Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime())
                .truncatedTo(ChronoUnit.SECONDS).atZone(TimeConfig.KST).toOffsetDateTime();
    }

    /** 앱이 켜져 있었는데 요청이 없던 때는 0이고, 앱이 꺼져 있던 때는 값이 없다. */
    static String requestsPerMinute(long window) {
        return "60 * sum(rate(http_server_requests_seconds_count{" + REQUESTS + "}[" + window + "s]))"
                + " or 0 * sum(" + APP_SCRAPED + " == 1)";
    }

    static String responseTime(long window) {
        return "histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{" + REQUESTS + "}["
                + window + "s])))";
    }

    static String cpuPercent(long window) {
        return "100 * (1 - avg(rate(node_cpu_seconds_total{mode=\"idle\"}[" + window + "s])))";
    }

    /**
     * increase는 늘어난 양만 세어, 24시간 안에 새로 생긴 값의 처음 크기를 놓친다. 그 값을 따로 더한다.
     * 한꺼번에 여러 건이 거절되면 처음부터 1보다 큰 값으로 기록되므로, 새로 생긴 값의 개수를 세면 안 된다.
     * Grafana 화면(hanchi-ops.json)과 같은 식이다.
     */
    private static String countInDay(String labels) {
        String metric = "http_server_requests_seconds_count{" + labels + "}";
        return "(sum(increase(" + metric + "[24h])) or vector(0))"
                + " + (sum(min_over_time(" + metric + "[24h]) unless " + metric + " offset 24h) or vector(0))";
    }
}
