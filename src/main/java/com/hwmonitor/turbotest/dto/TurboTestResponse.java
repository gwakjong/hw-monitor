package com.hwmonitor.turbotest.dto;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class TurboTestResponse {
    String action;
    boolean success;
    String message;
    TurboTestItem item;
    List<TurboTestItem> items;
    int count;
    Instant serverTime;
}
