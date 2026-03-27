package com.hwmonitor.usertest.dto;

import java.util.List;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class JMeterRunResponse {

    boolean available;
    boolean success;
    String runId;
    String command;
    String targetUrl;
    String statusMessage;
    int sampleCount;
    int successCount;
    int errorCount;
    double averageElapsedMs;
    long minElapsedMs;
    long maxElapsedMs;
    double throughputPerSecond;
    String dashboardUrl;
    String logUrl;
    String resultUrl;
    List<JMeterSampleResult> latestSamples;
}
