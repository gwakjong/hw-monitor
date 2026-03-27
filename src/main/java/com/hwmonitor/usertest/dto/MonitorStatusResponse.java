package com.hwmonitor.usertest.dto;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class MonitorStatusResponse {

    String pageUrl;
    String targetUrl;
    String jmeterHome;
    boolean jmeterInstalled;
    boolean jmeterExecutablePresent;
}
