package com.hwmonitor.usertest.service;

import com.hwmonitor.config.UserTestProperties;
import com.hwmonitor.usertest.dto.ApiRequestPayload;
import com.hwmonitor.usertest.dto.ApiResponsePayload;
import com.hwmonitor.usertest.dto.JMeterJobResponse;
import com.hwmonitor.usertest.dto.JMeterJobStatusResponse;
import com.hwmonitor.usertest.dto.RequestFlowSnapshot;
import com.hwmonitor.usertest.dto.JMeterRunRequest;
import com.hwmonitor.usertest.dto.JMeterSampleResult;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.FileCopyUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.HtmlUtils;

@Service
@RequiredArgsConstructor
public class JMeterService {

    private static final DateTimeFormatter RUN_ID_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final long DELAY_MS = 3000;

    private final UserTestProperties properties;
    private final RequestTrackingService requestTrackingService;
    private final RestClient restClient = RestClient.builder().build();
    private final ExecutorService jmeterExecutor = Executors.newCachedThreadPool();
    private final Map<String, JMeterJobState> jobs = new ConcurrentHashMap<>();

    public boolean isJMeterHomePresent() {
        return Files.isDirectory(Path.of(properties.getJmeterHome()));
    }

    public boolean isJMeterExecutablePresent() {
        return Files.isRegularFile(jmeterExecutable());
    }

    public ResponseEntity<?> sendRequest(ApiRequestPayload payload) {
        String targetUrl = normalizeTargetUrl(payload.getTargetUrl(), properties.getBaseUrl() + properties.getTargetPath());
        ApiRequestPayload requestPayload = new ApiRequestPayload();
        requestPayload.setTargetUrl(targetUrl);
        requestPayload.setUserName(payload.getUserName());
        requestPayload.setMessage(payload.getMessage());
        requestPayload.setRequestBody(payload.getRequestBody());

        try {
            String requestBody = buildRequestBody(
                    requestPayload.getRequestBody(),
                    requestPayload.getUserName(),
                    requestPayload.getMessage()
            );
            String body = restClient.post()
                    .uri(URI.create(targetUrl))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body);
        } catch (Exception ex) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body("Request failed: " + ex.getMessage());
        }
    }

    public ApiResponsePayload handleMonitoredEcho(ApiRequestPayload payload, String jobId, boolean delayed) {
        RequestTrackingService.RequestHandle handle = requestTrackingService.start(jobId, delayed ? "mixed-delayed" : "echo", delayed);
        long start = System.currentTimeMillis();
        try {
            if (delayed) {
                Thread.sleep(DELAY_MS);
            }
            return ApiResponsePayload.builder()
                    .status(delayed ? "OK_DELAYED" : "OK")
                    .pageEndpoint(properties.getBaseUrl() + properties.getPagePath())
                    .apiEndpoint(normalizeTargetUrl(payload.getTargetUrl(), properties.getBaseUrl() + properties.getTargetPath()))
                    .userName(payload.getUserName())
                    .message(payload.getMessage())
                    .serverTime(Instant.now())
                    .serverHost(resolveHostname())
                    .build();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Delayed request was interrupted.", ex);
        } finally {
            requestTrackingService.finish(handle, true, System.currentTimeMillis() - start);
        }
    }

    public JMeterJobResponse startTest(JMeterRunRequest request) {
        if (!isJMeterExecutablePresent()) {
            return JMeterJobResponse.builder()
                    .jobId("")
                    .status("FAILED")
                    .targetUrl(request.getTargetUrl())
                    .statusMessage("JMeter executable was not found: " + jmeterExecutable())
                    .build();
        }

        try {
            String jobId = UUID.randomUUID().toString();
            String runId = runId();
            Path runDir = Files.createDirectories(outputRoot().resolve(runId));
            Path resultsFile = runDir.resolve("results.jtl");
            Path logFile = runDir.resolve("jmeter.log");
            Path dashboardDir = runDir.resolve("dashboard");
            String targetUrl = normalizeTargetUrl(request.getTargetUrl(), properties.getBaseUrl() + properties.getTargetPath());
            JMeterJobState state = new JMeterJobState(jobId, runId, "RUNNING", targetUrl, "JMeter run is starting...", runDir);
            jobs.put(jobId, state);

            jmeterExecutor.submit(() -> executeJMeter(state, request, resultsFile, logFile, dashboardDir));

            return JMeterJobResponse.builder()
                    .jobId(jobId)
                    .runId(runId)
                    .status(state.status)
                    .targetUrl(targetUrl)
                    .statusMessage(state.statusMessage)
                    .dashboardUrl("/api/usertest/jmeter/dashboard/" + runId)
                    .rawReportUrl("/api/usertest/jmeter/report/" + runId)
                    .logPageUrl("/usertest/logs/" + jobId)
                    .logUrl("/api/usertest/jmeter/log/" + runId)
                    .resultUrl("/api/usertest/jmeter/result/" + runId)
                    .sampleCount(0)
                    .successCount(0)
                    .errorCount(0)
                    .averageElapsedMs(0)
                    .minElapsedMs(0)
                    .maxElapsedMs(0)
                    .throughputPerSecond(0)
                    .build();
        } catch (Exception ex) {
            return JMeterJobResponse.builder()
                    .jobId("")
                    .status("FAILED")
                    .targetUrl(request.getTargetUrl())
                    .statusMessage("JMeter run failed: " + ex.getMessage())
                    .build();
        }
    }

    public Optional<JMeterJobStatusResponse> jobStatus(String jobId) {
        JMeterJobState state = jobs.get(jobId);
        if (state == null) {
            return Optional.empty();
        }

        return Optional.of(JMeterJobStatusResponse.builder()
                .jobId(state.jobId)
                .runId(state.runId)
                .status(state.status)
                .completed(!"RUNNING".equals(state.status))
                .targetUrl(state.targetUrl)
                .statusMessage(state.statusMessage)
                .dashboardUrl("/api/usertest/jmeter/dashboard/" + state.runId)
                .rawReportUrl("/api/usertest/jmeter/report/" + state.runId)
                .logPageUrl("/usertest/logs/" + state.jobId)
                .logUrl("/api/usertest/jmeter/log/" + state.runId)
                .resultUrl("/api/usertest/jmeter/result/" + state.runId)
                .sampleCount(state.sampleCount)
                .successCount(state.successCount)
                .errorCount(state.errorCount)
                .averageElapsedMs(state.averageElapsedMs)
                .minElapsedMs(state.minElapsedMs)
                .maxElapsedMs(state.maxElapsedMs)
                .throughputPerSecond(state.throughputPerSecond)
                .logLines(readLastLines(state.runDir.resolve("jmeter.log"), 80))
                .requestFlow(requestTrackingService.snapshot(jobId))
                .build());
    }

    public ResponseEntity<String> renderDashboard(String runId, String section) {
        Path runPath = resolveRunPath(runId);
        if (!Files.isDirectory(runPath)) {
            return ResponseEntity.notFound().build();
        }

        try {
            JMeterSummary summary = parseResults(runPath.resolve("results.jtl"));
            String normalizedSection = normalizeSection(section);
            String rawReportUrl = "/api/usertest/jmeter/report/" + runId;
            String logUrl = "/api/usertest/jmeter/log/" + runId;
            String resultUrl = "/api/usertest/jmeter/result/" + runId;
            String html = dashboardLayout(
                    runId,
                    normalizedSection,
                    properties.getBaseUrl() + properties.getTargetPath(),
                    summary,
                    rawReportUrl,
                    logUrl,
                    resultUrl,
                    renderSectionContent(normalizedSection, summary, runId, rawReportUrl, logUrl, resultUrl)
            );

            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_HTML)
                    .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                    .body(html);
        } catch (IOException ex) {
            return ResponseEntity.internalServerError()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body("Failed to render dashboard: " + ex.getMessage());
        }
    }

    public ResponseEntity<?> serveReport(String runId, String path) {
        return serveFile(resolveDashboardPath(runId, path), MediaType.TEXT_HTML);
    }

    public ResponseEntity<?> serveRunFile(String runId, String fileName) {
        return serveFile(resolveRunPath(runId).resolve(fileName), MediaType.TEXT_PLAIN);
    }

    private void executeJMeter(JMeterJobState state, JMeterRunRequest request, Path resultsFile, Path logFile, Path dashboardDir) {
        try {
            List<String> command = buildCommand(state, request, resultsFile, logFile, dashboardDir);
            Process process = new ProcessBuilder(command)
                    .directory(outputRoot().toFile())
                    .redirectErrorStream(true)
                    .start();

            String processOutput = readFully(process.getInputStream());
            int exitCode = process.waitFor();
            JMeterSummary summary = parseResults(resultsFile);

            state.status = exitCode == 0 && summary.sampleCount() > 0 ? "COMPLETED" : "FAILED";
            state.statusMessage = exitCode == 0 ? "JMeter run completed" : processOutput;
            state.sampleCount = summary.sampleCount();
            state.successCount = summary.successCount();
            state.errorCount = summary.errorCount();
            state.averageElapsedMs = summary.averageElapsedMs();
            state.minElapsedMs = summary.minElapsedMs();
            state.maxElapsedMs = summary.maxElapsedMs();
            state.throughputPerSecond = summary.throughputPerSecond();
        } catch (Exception ex) {
            state.status = "FAILED";
            state.statusMessage = "JMeter run failed: " + ex.getMessage();
        }
    }

    private List<String> buildCommand(JMeterJobState state, JMeterRunRequest request, Path resultsFile, Path logFile, Path dashboardDir) {
        int threadCount = positive(request.getThreadCount(), 5);
        int rampUp = positive(request.getRampUpSeconds(), 3);
        int loopCount = positive(request.getLoopCount(), 10);
        String userName = safeJsonValue(request.getUserName(), "jmeter-user");
        URI targetUri = URI.create(normalizeTargetUrl(request.getTargetUrl(), properties.getBaseUrl() + properties.getTargetPath()));
        boolean scriptMode = "script".equalsIgnoreCase(request.getMode());
        String requestBody = scriptMode
                ? buildRequestBody(request.getRequestBody(), request.getUserName(), "JMeter script request")
                : buildRequestBody(null, request.getUserName(), "JMeter target request");

        List<String> command = new ArrayList<>();
        command.add(jmeterExecutable().toString());
        command.add("-n");
        command.add("-t");
        command.add(ensureTemplateFile().toString());
        command.add("-l");
        command.add(resultsFile.toString());
        command.add("-j");
        command.add(logFile.toString());
        command.add("-e");
        command.add("-o");
        command.add(dashboardDir.toString());
        command.add("-JtargetProtocol=" + targetUri.getScheme());
        command.add("-JtargetHost=" + targetUri.getHost());
        command.add("-JtargetPort=" + resolvedPort(targetUri));
        command.add("-JtargetPath=" + targetPathWithQuery(targetUri));
        command.add("-Jthreads=" + threadCount);
        command.add("-JrampUp=" + rampUp);
        command.add("-Jloops=" + loopCount);
        command.add("-JjobId=" + safeJsonValue(state.jobId, ""));
        command.add("-JrequestUser=" + userName);
        command.add("-Jmode=" + (scriptMode ? "script" : "target"));
        command.add("-JrequestBodyBase64=" + base64(requestBody));
        return command;
    }

    private String buildRequestBody(String requestBody, String userName, String message) {
        if (StringUtils.hasText(requestBody)) {
            return requestBody.trim();
        }
        return """
                {"userName":"%s","message":"%s"}
                """.formatted(
                jsonValue(defaultString(userName, "demo-user")),
                jsonValue(defaultString(message, ""))
        );
    }

    private String jsonValue(String value) {
        return defaultString(value, "")
                .replace("\\", "\\\\")
                .replace("\"", "\\\"");
    }

    private String base64(String value) {
        return Base64.getEncoder().encodeToString(defaultString(value, "{}").getBytes(StandardCharsets.UTF_8));
    }

    private String safeJsonValue(String value, String fallback) {
        String actual = StringUtils.hasText(value) ? value : fallback;
        return actual.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private ResponseEntity<?> serveFile(Path file, MediaType fallbackMediaType) {
        if (!Files.exists(file) || !Files.isRegularFile(file)) {
            return ResponseEntity.notFound().build();
        }

        Resource resource = new FileSystemResource(file);
        MediaType mediaType = detectMediaType(file, fallbackMediaType);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                .body(resource);
    }

    private MediaType detectMediaType(Path file, MediaType fallbackMediaType) {
        try {
            String contentType = Files.probeContentType(file);
            return StringUtils.hasText(contentType) ? MediaType.parseMediaType(contentType) : fallbackMediaType;
        } catch (IOException ex) {
            return fallbackMediaType;
        }
    }

    private JMeterSummary parseResults(Path resultsFile) throws IOException {
        if (!Files.exists(resultsFile)) {
            return new JMeterSummary(0, 0, 0, 0, 0, 0, List.of(), 0);
        }

        List<String> lines = Files.readAllLines(resultsFile, StandardCharsets.UTF_8);
        if (lines.size() <= 1) {
            return new JMeterSummary(0, 0, 0, 0, 0, 0, List.of(), 0);
        }

        String[] header = splitCsvLine(lines.get(0));
        Map<String, Integer> indexes = new LinkedHashMap<>();
        for (int i = 0; i < header.length; i++) {
            indexes.put(header[i], i);
        }

        int sampleCount = 0;
        int successCount = 0;
        long totalElapsed = 0;
        long minElapsed = Long.MAX_VALUE;
        long maxElapsed = Long.MIN_VALUE;
        long firstTimestamp = Long.MAX_VALUE;
        long lastTimestamp = Long.MIN_VALUE;
        List<JMeterSampleResult> latest = new ArrayList<>();

        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (!StringUtils.hasText(line)) {
                continue;
            }

            String[] row = splitCsvLine(line);
            long timestamp = longValue(row, indexes, "timeStamp");
            long elapsed = longValue(row, indexes, "elapsed");
            boolean success = Boolean.parseBoolean(stringValue(row, indexes, "success"));
            String label = stringValue(row, indexes, "label");
            String responseCode = stringValue(row, indexes, "responseCode");
            int allThreads = (int) longValue(row, indexes, "allThreads");

            sampleCount++;
            if (success) {
                successCount++;
            }
            totalElapsed += elapsed;
            minElapsed = Math.min(minElapsed, elapsed);
            maxElapsed = Math.max(maxElapsed, elapsed);
            firstTimestamp = Math.min(firstTimestamp, timestamp);
            lastTimestamp = Math.max(lastTimestamp, timestamp);

            latest.add(JMeterSampleResult.builder()
                    .timestamp(timestamp)
                    .elapsed(elapsed)
                    .label(label)
                    .responseCode(responseCode)
                    .success(success)
                    .threadCount(allThreads)
                    .build());
        }

        latest.sort(Comparator.comparingLong(JMeterSampleResult::getTimestamp).reversed());
        List<JMeterSampleResult> latestSamples = latest.stream().limit(10).toList();
        int errorCount = sampleCount - successCount;
        double average = sampleCount == 0 ? 0 : (double) totalElapsed / sampleCount;
        long durationMillis = Math.max(1, lastTimestamp - firstTimestamp);
        double throughput = sampleCount == 0 ? 0 : sampleCount / (durationMillis / 1000.0);

        return new JMeterSummary(
                sampleCount,
                successCount,
                errorCount,
                average,
                minElapsed == Long.MAX_VALUE ? 0 : minElapsed,
                maxElapsed == Long.MIN_VALUE ? 0 : maxElapsed,
                latestSamples,
                throughput
        );
    }

    private String[] splitCsvLine(String line) {
        return line.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1);
    }

    private long longValue(String[] row, Map<String, Integer> indexes, String key) {
        String value = stringValue(row, indexes, key);
        if (!StringUtils.hasText(value)) {
            return 0;
        }
        return Long.parseLong(value.replace("\"", ""));
    }

    private String stringValue(String[] row, Map<String, Integer> indexes, String key) {
        Integer index = indexes.get(key);
        if (index == null || index >= row.length) {
            return "";
        }
        return row[index].replace("\"", "");
    }

    private String readFully(InputStream inputStream) throws IOException {
        return new String(FileCopyUtils.copyToByteArray(inputStream), StandardCharsets.UTF_8);
    }

    private List<String> readLastLines(Path file, int limit) {
        try {
            if (!Files.exists(file)) {
                return List.of("Log file is not available yet.");
            }
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            int from = Math.max(0, lines.size() - limit);
            return lines.subList(from, lines.size());
        } catch (IOException ex) {
            return List.of("Failed to read log file: " + ex.getMessage());
        }
    }

    private String dashboardLayout(
            String runId,
            String section,
            String targetUrl,
            JMeterSummary summary,
            String rawReportUrl,
            String logUrl,
            String resultUrl,
            String content
    ) {
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>JMeter Dashboard %s</title>
                    <style>
                        :root {
                            --bg: #08111f;
                            --panel: #101b2d;
                            --panel-soft: #16243a;
                            --line: rgba(167, 193, 255, 0.12);
                            --text: #e9f1ff;
                            --muted: #8fa6c7;
                            --accent: #4dd0b5;
                            --accent-2: #5b8cff;
                            --danger: #ff7676;
                            --shadow: 0 24px 70px rgba(0, 0, 0, 0.35);
                        }
                        * { box-sizing: border-box; }
                        body {
                            margin: 0;
                            font-family: "Segoe UI", sans-serif;
                            color: var(--text);
                            background:
                                radial-gradient(circle at top left, rgba(91, 140, 255, 0.22), transparent 28%%),
                                radial-gradient(circle at top right, rgba(77, 208, 181, 0.18), transparent 24%%),
                                linear-gradient(180deg, #07101d 0%%, #0b1422 100%%);
                        }
                        a { color: inherit; }
                        .page { max-width: 1240px; margin: 0 auto; padding: 32px 20px 56px; }
                        .hero, .metrics, .content-grid { display: grid; gap: 18px; }
                        .hero { grid-template-columns: 0.34fr 0.66fr; margin-bottom: 18px; }
                        .metrics { grid-template-columns: repeat(4, minmax(0, 1fr)); margin-bottom: 18px; }
                        .content-grid { grid-template-columns: 1fr; }
                        .panel {
                            background: linear-gradient(180deg, rgba(16, 27, 45, 0.96), rgba(10, 19, 32, 0.96));
                            border: 1px solid var(--line);
                            border-radius: 24px;
                            box-shadow: var(--shadow);
                            padding: 24px;
                        }
                        h1 { margin: 0 0 10px; font-size: clamp(34px, 5vw, 56px); line-height: 1.03; }
                        h2 { margin: 0 0 10px; font-size: 22px; }
                        p, .muted { color: var(--muted); }
                        .chip {
                            display: inline-flex; align-items: center; gap: 8px;
                            padding: 8px 12px; border-radius: 999px;
                            border: 1px solid var(--line); background: rgba(255,255,255,0.04);
                            margin-bottom: 14px; font-size: 14px;
                        }
                        .dot { width: 10px; height: 10px; border-radius: 50%%; background: var(--accent); }
                        .tabs { display: flex; gap: 12px; flex-wrap: wrap; margin-top: 18px; }
                        .tabs a {
                            text-decoration: none; font-weight: 700; padding: 12px 16px; border-radius: 999px;
                            border: 1px solid var(--line); background: rgba(255,255,255,0.04);
                        }
                        .tabs a.active {
                            background: linear-gradient(90deg, var(--accent-2), var(--accent));
                            color: white; border-color: transparent;
                        }
                        .menu-list { display: grid; gap: 10px; }
                        .menu-list a {
                            text-decoration: none;
                            color: var(--text);
                            font-weight: 700;
                            padding: 14px 16px;
                            border-radius: 18px;
                            border: 1px solid var(--line);
                            background: rgba(255,255,255,0.03);
                            transition: background 0.2s ease, color 0.2s ease, transform 0.2s ease;
                        }
                        .menu-list a:hover {
                            background: #7ec3ff;
                            color: #04101c;
                            transform: translateX(4px);
                        }
                        .menu-list a.active {
                            background: linear-gradient(90deg, var(--accent-2), var(--accent));
                            color: white;
                            border-color: transparent;
                        }
                        .metric {
                            background: rgba(255,255,255,0.03);
                            border: 1px solid var(--line);
                            border-radius: 18px;
                            padding: 16px;
                        }
                        .metric .label { color: var(--muted); font-size: 13px; }
                        .metric .value { margin-top: 8px; font-size: 30px; font-weight: 800; }
                        .side-list, .artifact-list { display: grid; gap: 10px; }
                        .side-item, .artifact-item {
                            padding: 14px 16px; border-radius: 18px;
                            border: 1px solid var(--line); background: rgba(255,255,255,0.03);
                        }
                        .code {
                            margin-top: 12px; padding: 14px 16px; border-radius: 18px;
                            background: #060d18; border: 1px solid var(--line);
                            font-family: Consolas, monospace; font-size: 13px; overflow: auto; white-space: pre-wrap;
                        }
                        table { width: 100%%; border-collapse: collapse; margin-top: 12px; }
                        th, td { text-align: left; padding: 12px 10px; border-bottom: 1px solid var(--line); }
                        th { color: var(--muted); font-size: 13px; }
                        .ok { color: var(--accent); font-weight: 700; }
                        .fail { color: var(--danger); font-weight: 700; }
                        @media (max-width: 960px) {
                            .hero, .metrics { grid-template-columns: 1fr; }
                        }
                    </style>
                </head>
                    <body>
                    <div class="page">
                        <section class="hero">
                        <div class="panel">
                            <div class="chip"><span class="dot"></span> Navigation</div>
                            <div class="menu-list">
                                %s
                                <a href="%s" target="_blank" rel="noreferrer">Open Raw JMeter Report</a>
                                <a href="%s" target="_blank" rel="noreferrer">Open JMeter Log</a>
                                <a href="%s" target="_blank" rel="noreferrer">Open JTL Result</a>
                                <a href="/usertest" target="_blank" rel="noreferrer">Back to UserTest</a>
                            </div>
                        </div>
                        <div class="panel">
                            <div class="chip"><span class="dot"></span> Custom JMeter dashboard</div>
                            <h1>Run %s</h1>
                            <p>Dark dashboard with consistent section styling for overview, samples, and artifacts.</p>
                            <div class="tabs">
                                %s
                            </div>
                        </div>
                    </section>

                    <section class="metrics">
                        <div class="metric"><div class="label">Samples</div><div class="value">%d</div></div>
                        <div class="metric"><div class="label">Avg Response</div><div class="value">%.1f ms</div></div>
                        <div class="metric"><div class="label">Max Response</div><div class="value">%d ms</div></div>
                        <div class="metric"><div class="label">Throughput</div><div class="value">%.2f tps</div></div>
                    </section>

                    <section class="content-grid">
                        %s
                    </section>
                </div>
                </body>
                </html>
                """.formatted(
                escapeHtml(runId),
                sideMenu(runId, section),
                rawReportUrl,
                logUrl,
                resultUrl,
                escapeHtml(runId),
                navTabs(runId, section),
                summary.sampleCount(),
                summary.averageElapsedMs(),
                summary.maxElapsedMs(),
                summary.throughputPerSecond(),
                content
        );
    }

    private String renderSectionContent(
            String section,
            JMeterSummary summary,
            String runId,
            String rawReportUrl,
            String logUrl,
            String resultUrl
    ) {
        return switch (section) {
            case "samples" -> """
                    <div class="panel">
                        <h2>Latest Samples</h2>
                        <p>Recent requests captured in the JTL output for run %s.</p>
                        <table>
                            <thead>
                                <tr>
                                    <th>Timestamp</th>
                                    <th>Label</th>
                                    <th>Elapsed</th>
                                    <th>Code</th>
                                    <th>Status</th>
                                    <th>Threads</th>
                                </tr>
                            </thead>
                            <tbody>%s</tbody>
                        </table>
                    </div>
                    """.formatted(escapeHtml(runId), sampleRows(summary.latestSamples()));
            case "artifacts" -> """
                    <div class="panel">
                        <h2>Artifacts</h2>
                        <p>Use these links when you need the generated assets outside the custom dashboard.</p>
                        <div class="artifact-list">
                            <div class="artifact-item"><strong>Custom Overview</strong><div class="muted"><a href="/api/usertest/jmeter/dashboard/%s">/api/usertest/jmeter/dashboard/%s</a></div></div>
                            <div class="artifact-item"><strong>Custom Samples</strong><div class="muted"><a href="/api/usertest/jmeter/dashboard/%s/samples">/api/usertest/jmeter/dashboard/%s/samples</a></div></div>
                            <div class="artifact-item"><strong>Raw JMeter Report</strong><div class="muted"><a href="%s" target="_blank" rel="noreferrer">%s</a></div></div>
                            <div class="artifact-item"><strong>JMeter Log</strong><div class="muted"><a href="%s" target="_blank" rel="noreferrer">%s</a></div></div>
                            <div class="artifact-item"><strong>JTL Result</strong><div class="muted"><a href="%s" target="_blank" rel="noreferrer">%s</a></div></div>
                        </div>
                    </div>
                    """.formatted(
                    escapeHtml(runId), escapeHtml(runId),
                    escapeHtml(runId), escapeHtml(runId),
                    rawReportUrl, rawReportUrl,
                    logUrl, logUrl,
                    resultUrl, resultUrl
            );
            default -> """
                    <div class="panel">
                        <h2>Overview</h2>
                        <p>This section summarizes the run outcome and points to detailed sections with the same visual system.</p>
                        <div class="side-list">
                            <div class="side-item"><strong>Success Count</strong><div class="muted">%d</div></div>
                            <div class="side-item"><strong>Error Count</strong><div class="muted">%d</div></div>
                            <div class="side-item"><strong>Min Response</strong><div class="muted">%d ms</div></div>
                            <div class="side-item"><strong>Max Response</strong><div class="muted">%d ms</div></div>
                        </div>
                    </div>
                    <div class="panel">
                        <h2>Latest Samples Preview</h2>
                        <table>
                            <thead>
                                <tr>
                                    <th>Timestamp</th>
                                    <th>Label</th>
                                    <th>Elapsed</th>
                                    <th>Code</th>
                                    <th>Status</th>
                                    <th>Threads</th>
                                </tr>
                            </thead>
                            <tbody>%s</tbody>
                        </table>
                    </div>
                    """.formatted(
                    summary.successCount(),
                    summary.errorCount(),
                    summary.minElapsedMs(),
                    summary.maxElapsedMs(),
                    sampleRows(summary.latestSamples())
            );
        };
    }

    private String navTabs(String runId, String section) {
        return String.join(
                "",
                navTab(runId, "overview", section),
                navTab(runId, "samples", section),
                navTab(runId, "artifacts", section)
        );
    }

    private String sideMenu(String runId, String section) {
        return String.join(
                "",
                sideMenuItem("Overview", "/api/usertest/jmeter/dashboard/" + runId, "overview".equals(section)),
                sideMenuItem("Samples", "/api/usertest/jmeter/dashboard/" + runId + "/samples", "samples".equals(section)),
                sideMenuItem("Artifacts", "/api/usertest/jmeter/dashboard/" + runId + "/artifacts", "artifacts".equals(section))
        );
    }

    private String sideMenuItem(String label, String href, boolean active) {
        return "<a class=\"" + (active ? "active" : "") + "\" href=\"" + href + "\">" + escapeHtml(label) + "</a>";
    }

    private String navTab(String runId, String item, String currentSection) {
        String href = "overview".equals(item)
                ? "/api/usertest/jmeter/dashboard/" + runId
                : "/api/usertest/jmeter/dashboard/" + runId + "/" + item;
        String css = item.equals(currentSection) ? "active" : "";
        return "<a class=\"" + css + "\" href=\"" + href + "\">" + escapeHtml(capitalize(item)) + "</a>";
    }

    private String normalizeSection(String section) {
        if (!StringUtils.hasText(section)) {
            return "overview";
        }
        return switch (section.toLowerCase()) {
            case "overview", "samples", "artifacts" -> section.toLowerCase();
            default -> "overview";
        };
    }

    private String capitalize(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private String sampleRows(List<JMeterSampleResult> samples) {
        if (samples.isEmpty()) {
            return "<tr><td colspan=\"6\">No samples were captured for this run.</td></tr>";
        }

        StringBuilder builder = new StringBuilder();
        for (JMeterSampleResult sample : samples) {
            builder.append("<tr>")
                    .append("<td>").append(sample.getTimestamp()).append("</td>")
                    .append("<td>").append(escapeHtml(sample.getLabel())).append("</td>")
                    .append("<td>").append(sample.getElapsed()).append(" ms</td>")
                    .append("<td>").append(escapeHtml(sample.getResponseCode())).append("</td>")
                    .append("<td class=\"").append(sample.isSuccess() ? "ok" : "fail").append("\">")
                    .append(sample.isSuccess() ? "SUCCESS" : "FAIL")
                    .append("</td>")
                    .append("<td>").append(sample.getThreadCount()).append("</td>")
                    .append("</tr>");
        }
        return builder.toString();
    }

    private String percent(int successCount, int sampleCount) {
        if (sampleCount == 0) {
            return "0%";
        }
        return "%.1f%%".formatted((successCount * 100.0) / sampleCount);
    }

    private String escapeHtml(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private String normalizeTargetUrl(String targetUrl, String fallback) {
        return StringUtils.hasText(targetUrl) ? targetUrl.trim() : fallback;
    }

    private int resolvedPort(URI uri) {
        if (uri.getPort() > 0) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private String targetPathWithQuery(URI uri) {
        String path = StringUtils.hasText(uri.getPath()) ? uri.getPath() : "/";
        if (StringUtils.hasText(uri.getQuery())) {
            return path + "?" + uri.getQuery();
        }
        return path;
    }

    private String defaultString(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }

    private String resolveHostname() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (Exception ex) {
            return "unknown-host";
        }
    }

    private Path ensureTemplateFile() {
        try {
            Path templateDir = Files.createDirectories(outputRoot().resolve("template"));
            Path templateFile = templateDir.resolve("usertest-plan.jmx");
            Resource resource = new ClassPathResource("jmeter/usertest-plan.jmx");
            try (InputStream inputStream = resource.getInputStream()) {
                Files.write(templateFile, FileCopyUtils.copyToByteArray(inputStream));
            }
            return templateFile;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to prepare the JMeter template file", ex);
        }
    }

    private Path jmeterExecutable() {
        return Path.of(properties.getJmeterHome(), "bin", "jmeter.bat");
    }

    private Path outputRoot() throws IOException {
        return Files.createDirectories(Path.of(properties.getOutputDir()).toAbsolutePath());
    }

    private Path resolveRunPath(String runId) {
        return Path.of(properties.getOutputDir()).toAbsolutePath().resolve(runId).normalize();
    }

    private Path resolveDashboardPath(String runId, String path) {
        String sanitized = StringUtils.hasText(path) ? path.replaceFirst("^/+", "") : "index.html";
        Path file = resolveRunPath(runId).resolve("dashboard").resolve(sanitized).normalize();
        Path dashboardRoot = resolveRunPath(runId).resolve("dashboard").normalize();
        if (!file.startsWith(dashboardRoot)) {
            throw new IllegalArgumentException("The requested dashboard path is not allowed.");
        }
        return file;
    }

    private String runId() {
        return RUN_ID_FORMAT.format(Instant.now().atZone(ZoneId.systemDefault()));
    }

    private int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private record JMeterSummary(
            int sampleCount,
            int successCount,
            int errorCount,
            double averageElapsedMs,
            long minElapsedMs,
            long maxElapsedMs,
            List<JMeterSampleResult> latestSamples,
            double throughputPerSecond
    ) {
    }

    private static final class JMeterJobState {
        private final String jobId;
        private final String runId;
        private final String targetUrl;
        private final Path runDir;
        private volatile String status;
        private volatile String statusMessage;
        private volatile int sampleCount;
        private volatile int successCount;
        private volatile int errorCount;
        private volatile double averageElapsedMs;
        private volatile long minElapsedMs;
        private volatile long maxElapsedMs;
        private volatile double throughputPerSecond;

        private JMeterJobState(String jobId, String runId, String status, String targetUrl, String statusMessage, Path runDir) {
            this.jobId = jobId;
            this.runId = runId;
            this.status = status;
            this.targetUrl = targetUrl;
            this.statusMessage = statusMessage;
            this.runDir = runDir;
        }
    }
}
