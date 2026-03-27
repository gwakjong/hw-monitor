package com.hwmonitor.turbotest.dto;

import lombok.Data;

@Data
public class TurboTestRequest {

    private String action = "list";
    private Long id;
    private String name;
    private String phone;
    private Integer amount;
}
