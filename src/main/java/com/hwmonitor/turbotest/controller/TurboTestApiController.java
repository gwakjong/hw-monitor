package com.hwmonitor.turbotest.controller;

import com.hwmonitor.turbotest.dto.TurboTestRequest;
import com.hwmonitor.turbotest.dto.TurboTestResponse;
import com.hwmonitor.turbotest.service.TurboTestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/turbotest")
@Tag(name = "TurboTest")
public class TurboTestApiController {

    private final TurboTestService turboTestService;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "In-memory H2 데이터 입력/조회 API (action: insert/select/list/clear)")
    public TurboTestResponse execute(@RequestBody TurboTestRequest request) {
        return turboTestService.handle(request);
    }
}
