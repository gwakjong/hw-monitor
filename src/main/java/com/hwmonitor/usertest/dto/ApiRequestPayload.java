package com.hwmonitor.usertest.dto;

import lombok.Data;

@Data
public class ApiRequestPayload {

    private String targetUrl;
    private String userName;
    private String message;
    private String requestBody;
}
