package com.hwmonitor.usertest.service;

import com.hwmonitor.usertest.dto.RequestFlowSnapshot;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class RequestTrackingService {

    private static final long SLOW_THRESHOLD_MS = 1500;

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    private final Map<String, JobFlowState> jobStates = new ConcurrentHashMap<>();

    public RequestHandle start(String jobId, String endpointLabel, boolean delayedCandidate) {
        if (!StringUtils.hasText(jobId)) {
            return new RequestHandle("", "", delayedCandidate);
        }

        JobFlowState state = jobStates.computeIfAbsent(jobId, key -> new JobFlowState());
        String requestId = UUID.randomUUID().toString();
        RequestState requestState = new RequestState(requestId, endpointLabel, delayedCandidate, System.currentTimeMillis());
        state.activeRequests.put(requestId, requestState);
        state.addEvent("START  " + endpointLabel + "  " + Instant.now());

        scheduler.schedule(() -> markSlow(jobId, requestId), SLOW_THRESHOLD_MS, TimeUnit.MILLISECONDS);
        return new RequestHandle(jobId, requestId, delayedCandidate);
    }

    public void finish(RequestHandle handle, boolean success, long elapsedMs) {
        if (!StringUtils.hasText(handle.jobId())) {
            return;
        }
        JobFlowState state = jobStates.get(handle.jobId());
        if (state == null) {
            return;
        }
        RequestState requestState = state.activeRequests.remove(handle.requestId());
        if (requestState == null) {
            return;
        }
        state.completedRequestCount++;
        if (handle.delayedCandidate()) {
            state.delayedRequestCount++;
        }
        if (requestState.slow) {
            state.slowCompletedCount++;
        }
        state.addEvent((success ? "END    " : "FAIL   ") + requestState.endpointLabel + "  " + elapsedMs + " ms");
    }

    public RequestFlowSnapshot snapshot(String jobId) {
        JobFlowState state = jobStates.get(jobId);
        if (state == null) {
            return RequestFlowSnapshot.builder()
                    .activeRequestCount(0)
                    .slowRequestCount(0)
                    .completedRequestCount(0)
                    .delayedRequestCount(0)
                    .recentEvents(List.of())
                    .build();
        }

        int slowActive = (int) state.activeRequests.values().stream().filter(request -> request.slow).count();
        return RequestFlowSnapshot.builder()
                .activeRequestCount(state.activeRequests.size())
                .slowRequestCount(slowActive)
                .completedRequestCount(state.completedRequestCount)
                .delayedRequestCount(state.delayedRequestCount)
                .recentEvents(state.recentEvents())
                .build();
    }

    private void markSlow(String jobId, String requestId) {
        JobFlowState state = jobStates.get(jobId);
        if (state == null) {
            return;
        }
        RequestState requestState = state.activeRequests.get(requestId);
        if (requestState == null || requestState.slow) {
            return;
        }
        requestState.slow = true;
        state.addEvent("SLOW   " + requestState.endpointLabel + "  " + (System.currentTimeMillis() - requestState.startedAt) + " ms");
    }

    public record RequestHandle(String jobId, String requestId, boolean delayedCandidate) {
    }

    private static final class JobFlowState {
        private final Map<String, RequestState> activeRequests = new ConcurrentHashMap<>();
        private final Deque<String> recentEvents = new ArrayDeque<>();
        private volatile int completedRequestCount;
        private volatile int delayedRequestCount;
        private volatile int slowCompletedCount;

        private void addEvent(String event) {
            synchronized (recentEvents) {
                recentEvents.addFirst(event);
                while (recentEvents.size() > 40) {
                    recentEvents.removeLast();
                }
            }
        }

        private List<String> recentEvents() {
            synchronized (recentEvents) {
                return new ArrayList<>(recentEvents);
            }
        }
    }

    private static final class RequestState {
        private final String requestId;
        private final String endpointLabel;
        private final boolean delayedCandidate;
        private final long startedAt;
        private volatile boolean slow;

        private RequestState(String requestId, String endpointLabel, boolean delayedCandidate, long startedAt) {
            this.requestId = requestId;
            this.endpointLabel = endpointLabel;
            this.delayedCandidate = delayedCandidate;
            this.startedAt = startedAt;
        }
    }
}
