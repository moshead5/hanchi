package com.hanchi.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * @param url 기차표를 파는 제자리의 주소. 비어 있으면 화면에 기차표 메뉴가 나오지 않는다.
 */
@ConfigurationProperties("hanchi.train")
public record TrainProperties(String url) {

    boolean enabled() {
        return StringUtils.hasText(url);
    }

    /** 코드를 # 뒤에 붙여, 서버의 접속 기록이나 Referer에 남지 않게 한다. */
    String loginUrl(String code) {
        return (url.endsWith("/") ? url : url + "/") + "hanchi#code=" + code;
    }
}
