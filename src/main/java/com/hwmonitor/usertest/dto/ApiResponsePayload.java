package com.hwmonitor.usertest.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class ApiResponsePayload {

    String status;
    String pageEndpoint;
    String apiEndpoint;
    String userName;
    String message;
    Instant serverTime;
    String serverHost;
}
