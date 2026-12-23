package com.hanchi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class HanchiApplication {

    public static void main(String[] args) {
        SpringApplication.run(HanchiApplication.class, args);
    }
}
