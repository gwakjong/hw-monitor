package com.hwmonitor.turbotest.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class TurboTestItem {
    Long id;
    String name;
    String phone;
    Integer amount;
    Instant createdAt;
}
