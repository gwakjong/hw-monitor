package com.hwmonitor.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.usertest")
public class UserTestProperties {

    private String baseUrl = "http://localhost:18080";
    private String pagePath = "/usertest";
    private String targetPath = "/api/usertest/mixed";
    private String jmeterHome = "C:/work/bin/JMeter/apache-jmeter-5.6.3";
    private String outputDir = "build/usertest-jmeter";
}
