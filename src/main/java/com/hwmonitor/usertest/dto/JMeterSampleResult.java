package com.hwmonitor.usertest.dto;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class JMeterSampleResult {

    long timestamp;
    long elapsed;
    String label;
    String responseCode;
    boolean success;
    int threadCount;
}
