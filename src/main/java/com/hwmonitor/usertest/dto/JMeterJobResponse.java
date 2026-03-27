package com.hwmonitor.usertest.dto;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class JMeterJobResponse {

    String jobId;
    String runId;
    String status;
    String targetUrl;
    String statusMessage;
    String dashboardUrl;
    String rawReportUrl;
    String logPageUrl;
    String logUrl;
    String resultUrl;
    int sampleCount;
    int successCount;
    int errorCount;
    double averageElapsedMs;
    long minElapsedMs;
    long maxElapsedMs;
    double throughputPerSecond;
}
