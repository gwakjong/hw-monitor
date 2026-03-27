package com.hwmonitor.usertest.dto;

import lombok.Data;

@Data
public class JMeterRunRequest {

    private String mode = "script";
    private String targetUrl = "http://localhost:18080/api/usertest/mixed";
    private String script = "";
    private String requestBody = "{\"userName\":\"jmeter-user\",\"message\":\"script-mode request\",\"requestType\":\"script\"}";
    private Integer threadCount = 5;
    private Integer rampUpSeconds = 3;
    private Integer loopCount = 10;
    private String userName = "jmeter-user";
}
