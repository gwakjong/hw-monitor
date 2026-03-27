package com.hwmonitor.usertest.dto;

import java.util.List;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class JMeterJobStatusResponse {

    String jobId;
    String runId;
    String status;
    boolean completed;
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
    List<String> logLines;
    RequestFlowSnapshot requestFlow;
}
