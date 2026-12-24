package com.hanchi.monitoring;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param prometheusUrl 측정값을 모아 둔 Prometheus 주소. 비어 있으면 앱과 DB의 상태만 보여준다.
 */
@ConfigurationProperties("hanchi.monitoring")
public record MonitoringProperties(String prometheusUrl) {
}
