package com.hwmonitor.usertest.dto;

import java.util.List;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class RequestFlowSnapshot {

    int activeRequestCount;
    int slowRequestCount;
    int completedRequestCount;
    int delayedRequestCount;
    List<String> recentEvents;
}
