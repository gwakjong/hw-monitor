const { useEffect, useState } = React;
const EMPTY_MESSAGE = "\uD45C\uC2DC\uD560 \uB370\uC774\uD130\uAC00 \uC874\uC7AC\uD558\uC9C0 \uC54A\uC2B5\uB2C8\uB2E4";

function Metric({ label, value }) {
    return (
        <div className="metric">
            <div className="metric-label">{label}</div>
            <div className="metric-value">{value}</div>
        </div>
    );
}

function parseJobIdFromPath(pathname) {
    const match = pathname.match(/^\/usertest\/logs\/([^/]+)$/);
    return match ? decodeURIComponent(match[1]) : "";
}

function buildDefaultTargetUrl() {
    return "http://localhost:18080/api/usertest/mixed";
}

function buildDefaultRequestBody(userName, message, requestType) {
    return JSON.stringify({
        userName,
        message,
        requestType
    }, null, 2);
}

function ProgressBar({ label, value, total, tone }) {
    const base = Math.max(total, 1);
    const width = Math.max(0, Math.min(100, (value / base) * 100));
    return (
        <div className="progress-item">
            <div className="progress-head">
                <span>{label}</span>
                <span>{value}</span>
            </div>
            <div className="progress-track">
                <div className={`progress-fill ${tone}`} style={{ width: `${width}%` }}></div>
            </div>
        </div>
    );
}

function buildPerformanceSummary(job) {
    const avg = Number(job?.averageElapsedMs || 0);
    const max = Number(job?.maxElapsedMs || 0);
    const tps = Number(job?.throughputPerSecond || 0);
    const errors = Number(job?.errorCount || 0);

    if (errors > 0) {
        return "\uC131\uB2A5 \uC810\uAC80 \uACB0\uACFC, \uC694\uCCAD \uCC98\uB9AC \uACFC\uC815\uC5D0\uC11C \uC624\uB958\uAC00 \uBC1C\uC0DD\uD588\uC2B5\uB2C8\uB2E4. \uC624\uB958 \uAD6C\uAC04\uC744 \uC6B0\uC120 \uC815\uB9AC\uD55C \uB4A4 \uD3C9\uADE0 \uC751\uB2F5\uC2DC\uAC04\uACFC \uCD5C\uB300 \uC751\uB2F5\uC2DC\uAC04\uC744 \uB2E4\uC2DC \uD655\uC778\uD558\uB294 \uAC83\uC774 \uC88B\uC2B5\uB2C8\uB2E4.";
    }
    if (avg <= 300 && max <= 1500 && tps >= 8) {
        return "\uC131\uB2A5 \uC810\uAC80 \uACB0\uACFC, \uC804\uCCB4\uC801\uC73C\uB85C \uC548\uC815\uC801\uC778 \uC131\uB2A5\uC744 \uBCF4\uC774\uACE0 \uC788\uC2B5\uB2C8\uB2E4. \uD3C9\uADE0 \uC751\uB2F5\uC2DC\uAC04\uACFC \uCD5C\uB300 \uC751\uB2F5\uC2DC\uAC04\uC774 \uBAA8\uB450 \uC591\uD638\uD558\uBA70 \uCC98\uB9AC\uB7C9\uB3C4 \uCDA9\uBD84\uD55C \uC218\uC900\uC785\uB2C8\uB2E4.";
    }
    if (avg <= 800 && max <= 3000 && tps >= 3) {
        return "\uC131\uB2A5 \uC810\uAC80 \uACB0\uACFC, \uAE30\uBCF8 \uCC98\uB9AC \uC131\uB2A5\uC740 \uD655\uBCF4\uB418\uC5C8\uC9C0\uB9CC \uC21C\uAC04 \uC9C0\uC5F0\uC774 \uBCF4\uC774\uACE0 \uC788\uC2B5\uB2C8\uB2E4. \uCD5C\uB300 \uC751\uB2F5\uC2DC\uAC04 \uAD6C\uAC04\uACFC \uC9C0\uC5F0 \uC694\uCCAD \uBE44\uC728\uC744 \uD568\uAED8 \uC810\uAC80\uD558\uB294 \uAC83\uC774 \uC88B\uC2B5\uB2C8\uB2E4.";
    }
    return "\uC131\uB2A5 \uC810\uAC80 \uACB0\uACFC, \uC751\uB2F5 \uC9C0\uC5F0\uC774 \uBE44\uAD50\uC801 \uD06C\uAC8C \uB098\uD0C0\uB098\uACE0 \uC788\uC2B5\uB2C8\uB2E4. \uD3C9\uADE0 \uC751\uB2F5\uC2DC\uAC04, \uCD5C\uB300 \uC751\uB2F5\uC2DC\uAC04, \uCC98\uB9AC\uB7C9\uC744 \uAE30\uC900\uC73C\uB85C \uBCD1\uBAA9 \uAD6C\uAC04\uC744 \uC6B0\uC120 \uBD84\uC11D\uD574\uC57C \uD569\uB2C8\uB2E4.";
}

function LogPage() {
    const [job, setJob] = useState(null);
    const [error, setError] = useState("");
    const [eventsOpen, setEventsOpen] = useState(false);
    const jobId = parseJobIdFromPath(window.location.pathname);

    useEffect(() => {
        let timerId;

        const load = async () => {
            try {
                const response = await fetch(`/api/usertest/jmeter/jobs/${jobId}`);
                if (!response.ok) {
                    throw new Error("Job status could not be loaded.");
                }
                const data = await response.json();
                setJob(data);
                if (!data.completed) {
                    timerId = window.setTimeout(load, 1500);
                }
            } catch (err) {
                setError(err.message);
            }
        };

        load();
        return () => {
            if (timerId) {
                window.clearTimeout(timerId);
            }
        };
    }, [jobId]);

    const requestFlow = job?.requestFlow || {
        activeRequestCount: 0,
        slowRequestCount: 0,
        completedRequestCount: 0,
        delayedRequestCount: 0,
        recentEvents: []
    };
    const flowTotal = Math.max(
        requestFlow.activeRequestCount + requestFlow.completedRequestCount,
        requestFlow.slowRequestCount,
        requestFlow.delayedRequestCount,
        1
    );

    return (
        <div className="page">
            <section className="hero hero-runtime">
                <div className="hero-card runtime-hero-main">
                    <div className="status-chip">
                        <span className={`status-dot ${job?.completed && job?.status !== "COMPLETED" ? "offline" : ""}`}></span>
                        {job ? `${job.status} - ${job.jobId}` : "Loading job status"}
                    </div>
                    <h1>JMeter Runtime Log</h1>
                    <p>실행 중인 JMeter 작업 상태와 실제 요청 흐름을 실시간으로 확인하는 모니터링 화면입니다.</p>
                    <div className="actions">
                        <button className="secondary" onClick={() => window.location.href = "/usertest"}>Back</button>
                        {job?.dashboardUrl && job.completed && (
                            <button className="primary" onClick={() => window.open(job.dashboardUrl, "_blank", "noopener,noreferrer")}>
                                Open Dashboard
                            </button>
                        )}
                    </div>
                </div>
                <div className="hero-card hero-side">
                    <div>
                        <strong>Status Message</strong>
                        <p>{job?.statusMessage || "Waiting for response..."}</p>
                    </div>
                    <div className="status-poll-note">
                        {job?.completed ? "Job completed" : "Polling every 1.5 seconds"}
                    </div>
                </div>
            </section>

            {error && (
                <section className="panel">
                    <h2>Error</h2>
                    <p>{error}</p>
                </section>
            )}

            {job && (
                <>
                    <section className="panel runtime-progress-panel">
                        <div className="runtime-progress-head">
                            <h2>Runtime Progress</h2>
                            <p>{job.completed ? "Final request-flow snapshot" : "Live request-flow snapshot"}</p>
                        </div>
                        <div className="progress-stack progress-stack-wide">
                            <ProgressBar label="Active Requests" value={requestFlow.activeRequestCount} total={flowTotal} tone="active" />
                            <ProgressBar label="Slow Requests" value={requestFlow.slowRequestCount} total={flowTotal} tone="slow" />
                            <ProgressBar label="Completed Requests" value={requestFlow.completedRequestCount} total={flowTotal} tone="completed" />
                            <ProgressBar label="Delayed Requests" value={requestFlow.delayedRequestCount} total={flowTotal} tone="delayed" />
                        </div>
                    </section>

                    <section className="panel">
                        <div className="metrics">
                            <Metric label="Request" value={job.sampleCount} />
                            <Metric label="Success" value={job.successCount} />
                            <Metric label="Errors" value={job.errorCount} />
                            <Metric label="Avg (ms)" value={Number(job.averageElapsedMs || 0).toFixed(1)} />
                            <Metric label="Max (ms)" value={job.maxElapsedMs} />
                            <Metric label="TPS" value={Number(job.throughputPerSecond || 0).toFixed(2)} />
                        </div>
                    </section>

                    <section className="panel">
                        <h2>Runtime Review</h2>
                        <p>실제 요청 흐름 이벤트는 팝업에서 확인하고, 하단 문구에서 현재 성능 상태를 빠르게 판단할 수 있습니다.</p>
                        <div className="actions">
                            <button className="secondary" onClick={() => setEventsOpen(true)}>Request Flow Events 보기</button>
                        </div>
                        <div className="summary-card">{buildPerformanceSummary(job)}</div>
                    </section>
                </>
            )}

            {eventsOpen && (
                <div className="modal-backdrop" onClick={() => setEventsOpen(false)}>
                    <div className="modal-card" onClick={(event) => event.stopPropagation()}>
                        <div className="actions">
                            <button className="secondary" onClick={() => setEventsOpen(false)}>닫기</button>
                        </div>
                        <h2>Request Flow Events</h2>
                        <p>실제 요청 수명주기를 기준으로 수집된 이벤트입니다.</p>
                        {(requestFlow.recentEvents || []).length > 0 ? (
                            <div className="event-list">
                                {requestFlow.recentEvents.map((event, index) => (
                                    <div className="event-item" key={`${event}-${index}`}>{event}</div>
                                ))}
                            </div>
                        ) : (
                            <div className="empty-state">{EMPTY_MESSAGE}</div>
                        )}
                    </div>
                </div>
            )}
        </div>
    );
}

function App() {
    const [status, setStatus] = useState(null);
    const [requestForm, setRequestForm] = useState({
        targetUrl: buildDefaultTargetUrl(),
        userName: "demo-user",
        requestBody: buildDefaultRequestBody("demo-user", "real request", "target")
    });
    const [runForm, setRunForm] = useState({
        mode: "script",
        targetUrl: buildDefaultTargetUrl(),
        requestBody: buildDefaultRequestBody("jmeter-user", "script-mode request", "script"),
        threadCount: 5,
        rampUpSeconds: 3,
        loopCount: 10,
        userName: "jmeter-user"
    });
    const [requestResponse, setRequestResponse] = useState(null);
    const [runResponse, setRunResponse] = useState(null);
    const [busy, setBusy] = useState(false);
    const jmeterReady = Boolean(status?.jmeterInstalled && status?.jmeterExecutablePresent);

    useEffect(() => {
        fetch("/api/usertest/monitor-status")
            .then((response) => response.json())
            .then(setStatus)
            .catch(() => {
                setStatus({
                    pageUrl: "http://localhost:18080/usertest",
                    targetUrl: "http://localhost:18080/api/usertest/echo",
                    jmeterInstalled: false,
                    jmeterExecutablePresent: false,
                    jmeterHome: "status lookup failed"
                });
            });
    }, []);

    const updateRequestForm = (event) => {
        const { name, value } = event.target;
        setRequestForm((current) => ({ ...current, [name]: value }));
    };

    const updateRunForm = (event) => {
        const { name, value } = event.target;
        setRunForm((current) => ({ ...current, [name]: value }));
    };

    const sendRequest = async () => {
        setBusy(true);
        try {
            const response = await fetch("/api/usertest/request", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(requestForm)
            });
            const text = await response.text();
            try {
                setRequestResponse(JSON.parse(text));
            } catch {
                setRequestResponse({ rawResponse: text });
            }
        } finally {
            setBusy(false);
        }
    };

    const runJMeter = async () => {
        setBusy(true);
        try {
            const response = await fetch("/api/usertest/jmeter/run", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    ...runForm,
                    threadCount: Number(runForm.threadCount),
                    rampUpSeconds: Number(runForm.rampUpSeconds),
                    loopCount: Number(runForm.loopCount)
                })
            });
            const data = await response.json();
            setRunResponse(data);
            if (data.logPageUrl) {
                window.location.href = data.logPageUrl;
            }
        } finally {
            setBusy(false);
        }
    };

    return (
        <div className="page">
            <section className="hero">
                <div className="hero-card brand-hero">
                    <div className="brand-copy">
                        <div className="eyebrow">KBIZ Load Test Console</div>
                        <h1>KBIZ 노란우산 통합 플랫폼 구축 부하테스트용</h1>
                        <p>실제 요청 검증과 JMeter 부하 테스트를 한 화면에서 안정적으로 수행할 수 있도록 구성한 운영형 테스트 콘솔입니다.</p>
                    </div>
                </div>
            </section>

            <section className="overview-strip">
                <div className={`status-bar-card ${jmeterReady ? "ready" : "stop"}`}>
                    <div className="status-bar-label">JMeter Status</div>
                    <div className={`status-pill ${jmeterReady ? "ready" : "stop"}`}>
                        <span className={`status-led ${jmeterReady ? "ready" : "stop"}`}></span>
                        <strong>{jmeterReady ? "Ready" : "Stop"}</strong>
                    </div>
                </div>
            </section>

            <section className="grid">
                <div className="panel stack-card">
                    <div className="section-head">
                        <h2>Run JMeter Monitor</h2>
                        <p>호출 방식을 선택한 뒤 동시 접속자, Ramp-up, 반복 횟수를 설정해 부하를 실행하고 결과를 런타임 로그 화면에서 바로 확인합니다.</p>
                    </div>
                    <div className="field-grid">
                        <div className="field full">
                            <label>호출 방식</label>
                            <div className="option-row">
                                <label className="option-pill">
                                    <input
                                        type="radio"
                                        name="mode"
                                        value="target"
                                        checked={runForm.mode === "target"}
                                        onChange={updateRunForm}
                                    />
                                    <span>Target URL</span>
                                </label>
                                <label className="option-pill">
                                    <input
                                        type="radio"
                                        name="mode"
                                        value="script"
                                        checked={runForm.mode === "script"}
                                        onChange={updateRunForm}
                                    />
                                    <span>스크립트</span>
                                </label>
                            </div>
                        </div>
                        <div className="field full">
                            <label>Target URL</label>
                            <input name="targetUrl" value={runForm.targetUrl} onChange={updateRunForm} />
                        </div>
                        {runForm.mode === "script" && (
                            <div className="field full">
                                <label>POST Body</label>
                                <textarea name="requestBody" value={runForm.requestBody} onChange={updateRunForm} />
                            </div>
                        )}
                        {runForm.mode === "target" && (
                            <div className="field full">
                                <div className="panel-note">Target URL 모드는 지정한 URL로 기본 요청 본문을 사용해 호출합니다.</div>
                            </div>
                        )}
                        <div className="field">
                            <label>Concurrent Users</label>
                            <input type="number" name="threadCount" value={runForm.threadCount} onChange={updateRunForm} />
                            <div className="panel-note">동시에 요청을 보내는 사용자 수입니다.</div>
                        </div>
                        <div className="field">
                            <label>Ramp-up Sec</label>
                            <input type="number" name="rampUpSeconds" value={runForm.rampUpSeconds} onChange={updateRunForm} />
                        </div>
                        <div className="field">
                            <label>Loops</label>
                            <input type="number" name="loopCount" value={runForm.loopCount} onChange={updateRunForm} />
                        </div>
                        <div className="field">
                            <label>JMeter User</label>
                            <input name="userName" value={runForm.userName} onChange={updateRunForm} />
                        </div>
                    </div>
                    <div className="actions">
                        <button className="primary" onClick={runJMeter} disabled={busy}>Run JMeter Monitor</button>
                    </div>

                    {runResponse && (
                        <>
                            <div className="metrics">
                                <Metric label="Request" value={runResponse.sampleCount} />
                                <Metric label="Success" value={runResponse.successCount} />
                                <Metric label="Errors" value={runResponse.errorCount} />
                                <Metric label="Avg (ms)" value={Number(runResponse.averageElapsedMs || 0).toFixed(1)} />
                                <Metric label="Max (ms)" value={runResponse.maxElapsedMs} />
                                <Metric label="TPS" value={Number(runResponse.throughputPerSecond || 0).toFixed(2)} />
                            </div>

                            <div className="links">
                                {runResponse.dashboardUrl && <a href={runResponse.dashboardUrl} target="_blank" rel="noreferrer">JMeter Dashboard</a>}
                                {runResponse.logUrl && <a href={runResponse.logUrl} target="_blank" rel="noreferrer">JMeter Log</a>}
                                {runResponse.resultUrl && <a href={runResponse.resultUrl} target="_blank" rel="noreferrer">JTL Result</a>}
                            </div>

                            <div className="response-box">
                                <pre>{runResponse.statusMessage}</pre>
                            </div>

                            <table>
                                <thead>
                                <tr>
                                    <th>Time</th>
                                    <th>Label</th>
                                    <th>Elapsed</th>
                                    <th>Code</th>
                                    <th>Status</th>
                                    <th>Threads</th>
                                </tr>
                                </thead>
                                <tbody>
                                {(runResponse.latestSamples || []).length > 0 ? (
                                    (runResponse.latestSamples || []).map((sample, index) => (
                                        <tr key={`${sample.timestamp}-${index}`}>
                                            <td>{new Date(sample.timestamp).toLocaleString()}</td>
                                            <td>{sample.label}</td>
                                            <td>{sample.elapsed} ms</td>
                                            <td>{sample.responseCode}</td>
                                            <td className={sample.success ? "success" : "error"}>
                                                {sample.success ? "SUCCESS" : "FAIL"}
                                            </td>
                                            <td>{sample.threadCount}</td>
                                        </tr>
                                    ))
                                ) : (
                                    <tr>
                                        <td colSpan="6">{EMPTY_MESSAGE}</td>
                                    </tr>
                                )}
                                </tbody>
                            </table>
                        </>
                    )}
                    {!runResponse && (
                        <div className="empty-state">{EMPTY_MESSAGE}</div>
                    )}
                </div>

                <div className="panel stack-card">
                    <div className="section-head">
                        <h2>Send Real Request</h2>
                        <p>지정한 URL로 즉시 요청을 전달하고 응답 본문을 확인합니다. 실제 API 응답 구조를 빠르게 검증할 때 사용하는 영역입니다.</p>
                    </div>
                    <div className="field-grid">
                        <div className="field full">
                            <label>Target URL</label>
                            <input name="targetUrl" value={requestForm.targetUrl} onChange={updateRequestForm} />
                        </div>
                        <div className="field full">
                            <label>POST Body</label>
                            <textarea name="requestBody" value={requestForm.requestBody} onChange={updateRequestForm} />
                        </div>
                        <div className="field">
                            <label>User Name</label>
                            <input name="userName" value={requestForm.userName} onChange={updateRequestForm} />
                        </div>
                    </div>
                    <div className="actions">
                        <button className="primary" onClick={sendRequest} disabled={busy}>Send Real Request</button>
                    </div>
                    {requestResponse && (
                        <div className="response-box">
                            <pre>{JSON.stringify(requestResponse, null, 2)}</pre>
                        </div>
                    )}
                    {!requestResponse && (
                        <div className="empty-state">{EMPTY_MESSAGE}</div>
                    )}
                </div>
            </section>
        </div>
    );
}

if (window.location.pathname.startsWith("/usertest/logs/")) {
    ReactDOM.createRoot(document.getElementById("root")).render(<LogPage />);
} else {
    ReactDOM.createRoot(document.getElementById("root")).render(<App />);
}
