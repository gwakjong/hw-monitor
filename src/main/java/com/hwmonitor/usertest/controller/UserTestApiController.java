package com.hwmonitor.usertest.controller;

import com.hwmonitor.config.UserTestProperties;
import com.hwmonitor.usertest.dto.ApiRequestPayload;
import com.hwmonitor.usertest.dto.ApiResponsePayload;
import com.hwmonitor.usertest.dto.JMeterJobResponse;
import com.hwmonitor.usertest.dto.JMeterJobStatusResponse;
import com.hwmonitor.usertest.dto.JMeterRunRequest;
import com.hwmonitor.usertest.dto.MonitorStatusResponse;
import com.hwmonitor.usertest.service.JMeterService;
import io.swagger.v3.oas.annotations.Operation;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestHeader;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/usertest")
public class UserTestApiController {

    private final JMeterService jMeterService;
    private final UserTestProperties properties;

    @GetMapping("/monitor-status")
    @Operation(summary = "Check JMeter and endpoint status")
    public MonitorStatusResponse monitorStatus() {
        return MonitorStatusResponse.builder()
                .pageUrl(properties.getBaseUrl() + properties.getPagePath())
                .targetUrl(properties.getBaseUrl() + properties.getTargetPath())
                .jmeterHome(properties.getJmeterHome())
                .jmeterInstalled(jMeterService.isJMeterHomePresent())
                .jmeterExecutablePresent(jMeterService.isJMeterExecutablePresent())
                .build();
    }

    @PostMapping(value = "/echo", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Test API invoked by the UI and JMeter")
    public ApiResponsePayload echo(
            @RequestBody ApiRequestPayload payload,
            @RequestHeader(value = "X-Job-Id", required = false) String jobId
    ) {
        return jMeterService.handleMonitoredEcho(payload, jobId, false);
    }

    @PostMapping(value = "/echo-delayed", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Delayed API used to simulate slow requests")
    public ApiResponsePayload echoDelayed(
            @RequestBody ApiRequestPayload payload,
            @RequestHeader(value = "X-Job-Id", required = false) String jobId
    ) {
        return jMeterService.handleMonitoredEcho(payload, jobId, true);
    }

    @PostMapping(value = "/mixed", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Monitored API with a 10 percent delayed request ratio")
    public ApiResponsePayload mixed(
            @RequestBody ApiRequestPayload payload,
            @RequestHeader(value = "X-Job-Id", required = false) String jobId
    ) {
        boolean delayed = ThreadLocalRandom.current().nextInt(10) == 0;
        return jMeterService.handleMonitoredEcho(payload, jobId, delayed);
    }

    @PostMapping(value = "/request", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Proxy a user-defined JSON request")
    public ResponseEntity<?> request(@RequestBody ApiRequestPayload payload) {
        return jMeterService.sendRequest(payload);
    }

    @PostMapping(value = "/jmeter/run", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Run the JMeter load test")
    public JMeterJobResponse runJMeter(@RequestBody JMeterRunRequest request) {
        return jMeterService.startTest(request);
    }

    @GetMapping("/jmeter/jobs/{jobId}")
    public ResponseEntity<JMeterJobStatusResponse> jobStatus(@PathVariable String jobId) {
        return jMeterService.jobStatus(jobId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/jmeter/dashboard/{runId}")
    public ResponseEntity<?> dashboardIndex(@PathVariable String runId) {
        return jMeterService.renderDashboard(runId, "overview");
    }

    @GetMapping("/jmeter/dashboard/{runId}/{section}")
    public ResponseEntity<?> dashboardSection(@PathVariable String runId, @PathVariable String section) {
        return jMeterService.renderDashboard(runId, section);
    }

    @GetMapping("/jmeter/report/{runId}")
    public ResponseEntity<?> rawDashboardIndex(@PathVariable String runId) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, "/api/usertest/jmeter/report/" + runId + "/")
                .build();
    }

    @GetMapping("/jmeter/report/{runId}/")
    public ResponseEntity<?> rawDashboardIndexSlash(@PathVariable String runId) {
        return jMeterService.serveReport(runId, "index.html");
    }

    @GetMapping("/jmeter/report/{runId}/**")
    public ResponseEntity<?> rawDashboardAsset(@PathVariable String runId, HttpServletRequest request) {
        String prefix = "/api/usertest/jmeter/report/" + runId + "/";
        String path = request.getRequestURI().startsWith(prefix)
                ? request.getRequestURI().substring(prefix.length())
                : "index.html";
        return jMeterService.serveReport(runId, path);
    }

    @GetMapping("/jmeter/log/{runId}")
    public ResponseEntity<?> log(@PathVariable String runId) {
        return jMeterService.serveRunFile(runId, "jmeter.log");
    }

    @GetMapping("/jmeter/result/{runId}")
    public ResponseEntity<?> result(@PathVariable String runId) {
        return jMeterService.serveRunFile(runId, "results.jtl");
    }

    private String resolveHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException ex) {
            return "unknown-host";
        }
    }
}
