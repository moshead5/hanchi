package com.hanchi.monitoring;

import com.hanchi.common.config.TimeConfig;
import com.hanchi.monitoring.ServerStatusResponse.Disk;
import com.hanchi.monitoring.ServerStatusResponse.Traffic;
import java.lang.management.ManagementFactory;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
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

    /** 이 화면이 스스로 보내는 요청을 세면 접속이 없어도 0이 되지 않는다. */
    private static final String REQUESTS = "uri=~\"/api/.*\",uri!=\"" + ServerStatusController.PATH + "\"";

    static final String APP_SCRAPED = "up{job=\"hanchi\"}";
    static final String REQUESTS_PER_MINUTE =
            "60 * sum(rate(http_server_requests_seconds_count{" + REQUESTS + "}[5m])) or vector(0)";
    static final String RESPONSE_TIME =
            "histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{" + REQUESTS + "}[5m])))";
    static final String ERRORS = countInDay("uri=~\"/api/.*\",status=~\"5..\",status!=\"503\"");
    static final String REJECTED = countInDay("uri=~\"/api/.*\",status=\"503\"");
    static final String DISK_TOTAL = "node_filesystem_size_bytes{mountpoint=\"/\"}";
    static final String DISK_AVAILABLE = "node_filesystem_avail_bytes{mountpoint=\"/\"}";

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

    /**
     * increase는 늘어난 양만 세어, 1에서 시작하는 첫 오류를 놓친다. 24시간 안에 새로 생긴 값마다 1을 더한다.
     * Grafana 화면(hanchi-ops.json)과 같은 식이다.
     */
    private static String countInDay(String labels) {
        String metric = "http_server_requests_seconds_count{" + labels + "}";
        return "(sum(increase(" + metric + "[24h])) or vector(0))"
                + " + (count(last_over_time(" + metric + "[24h]) unless " + metric + " offset 24h) or vector(0))";
    }
}
