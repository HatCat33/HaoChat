import { execFile } from "node:child_process";
import { createServer } from "node:http";
import { existsSync } from "node:fs";
import { mkdir, mkdtemp, readFile, rm } from "node:fs/promises";
import { join, resolve } from "node:path";
import { promisify } from "node:util";
import assert from "node:assert/strict";
import test from "node:test";

const root = new URL("../../src/main/resources/static/", import.meta.url);
const binary = [
    process.env.HAOCHAT_TEST_BROWSER,
    "C:/Program Files/Google/Chrome/Application/chrome.exe",
    "C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe"
].find(p => p && existsSync(p));
if (!binary || !process.env.HAOCHAT_TEST_BROWSER_TEMP) {
    throw new Error("Set HAOCHAT_TEST_BROWSER_TEMP and provide a local Chromium browser.");
}
const temp = resolve(process.env.HAOCHAT_TEST_BROWSER_TEMP);
await mkdir(temp, {recursive: true});

// Runs only on the test server. No logged-in browser, backend or persistent account is used.
function fixtures() {
    const mode = new URLSearchParams(location.search).get("mode");
    const events = window.fixtureEvents = {reads: 0, writes: 0, confirms: 0, errors: 0, integrations: 0};
    window.addEventListener("error", () => events.errors++);
    window.addEventListener("unhandledrejection", () => events.errors++);
    window.confirm = () => { events.confirms++; return false; };
    if (mode !== "anonymous") sessionStorage.setItem("haochatSession", JSON.stringify({accessToken: "synthetic-only"}));
    window.fetch = async (input, options = {}) => {
        if (options.method && options.method !== "GET") {
            events.writes++;
            throw new Error("Mutation forbidden in browser fixtures");
        }
        events.reads++;
        const path = new URL(input, location.href).pathname;
        // Exercise late directory responses on every run, beyond the old 50 ms probe.
        if (mode === "directory" && path.endsWith("/directory")) {
            await new Promise(resolve => setTimeout(resolve, 150));
        }
        let value = [];
        if (path.endsWith("/identity/me")) value = {
            userId: "actor", displayName: "Tester", username: "tester", tenantName: "Test", role: "MEMBER"
        };
        if (path.endsWith("/admin/access")) value = {operations: mode !== "denied", securityAuditor: false,
            trustedDevice: mode === "integrations", enterpriseAdmin: mode === "policies"};
        if (path.endsWith("/operations/integrations")) {
            events.integrations++;
            if (events.integrations === 2) return Response.json({}, {status: 403});
            value = [{name: "OFFICE", status: "BLOCKED", detail: "must-not-display"},
                {name: "SMS_CODE", status: "READY", code: "CONFIGURED"}];
        }
        if (path.endsWith("/dashboard")) value = {
            tenantCount: 1, activeUsers: 2, messages: 3, files: 4, approvals: 0, clockRecords: 0, openAlerts: 2
        };
        if (path.endsWith("/rtc/policy")) value = {enabled: false, mediaEnabled: false, audioEnabled: false,
            videoEnabled: false, qualityTelemetryEnabled: false, weakNetworkAudioFirst: true,
            allowedMemberType: "INTERNAL_ONLY", maxConcurrentCalls: 20, maxConcurrentVideoCalls: 5,
            ringTimeoutSeconds: 30, reconnectTimeoutSeconds: 20};
        if (path.endsWith("/meetings/policy")) value = {enabled: false, maxParticipants: 10, memberVideoEnabled: false,
            screenShareEnabled: false, recordingEnabled: false};
        if (path.endsWith("/files/policy")) value = {externalSharingEnabled: false, retentionDays: 90,
            watermarkEnabled: true, dynamicWatermarkEnabled: false, externalOfficeEnabled: false, externalOfficeAdapter: "disabled"};
        if (path.endsWith("/directory")) value = ["INTERNAL", "EXTERNAL"].map((memberType, i) => ({
            id: String(i), displayName: i ? "Beta" : "Alpha", username: "user" + i, memberType, status: "ACTIVE"
        }));
        if (path.endsWith("/risk-alerts")) value = ["Alpha", "Beta"].map((title, i) => ({
            id: String(i), title, status: "OPEN", severity: "HIGH", summary: "Review", type: "TEST",
            occurrenceCount: 1, lastSeenAt: "2026-12-19T02:00:00Z"
        }));
        if (path.endsWith("/webhook-deliveries")) value = ["Alpha", "Beta"].map((id, i) => ({
            id, eventType: "TEST_" + id, applicationId: "app", status: i ? "SUCCESS" : "DEAD_LETTER",
            attemptCount: 1, createdAt: "2026-12-19T02:00:00Z", attempts: [{attemptNo: 1, status: "FAILED"}]
        }));
        return Response.json(value);
    };
}

async function probe() {
    const events = window.fixtureEvents;
    const mode = new URLSearchParams(location.search).get("mode");
    const el = id => document.getElementById(id);
    const has = (id, text) => el(id).textContent.includes(text);
    const check = (ok, label) => { if (!ok) throw new Error(label); };
    const input = (id, text, type = "input") => {
        el(id).value = text;
        el(id).dispatchEvent(new Event(type, {bubbles: true}));
    };
    const tick = () => new Promise(resolve => setTimeout(resolve, 50));
    async function waitForDirectory() {
        for (let attempt = 0; attempt < 30; attempt++) {
            if (getComputedStyle(el("content")).display !== "none" &&
                has("members", "Alpha") && has("members", "Beta")) return;
            await tick();
        }
        throw new Error("directory-ready-timeout");
    }
    let result = "passed";
    try {
        if (mode === "directory") await waitForDirectory();
        else await tick();
        if (mode === "anonymous" || mode === "denied") {
            check(events.reads === (mode === "anonymous" ? 0 : 2), "read-limit");
            check(getComputedStyle(el("content")).display === "none", "hidden-content");
        } else {
            check(getComputedStyle(el("content")).display !== "none", "loaded");
            if (mode === "directory") {
                check(has("members", "Alpha") && has("members", "Beta"), "member-list");
                check(getComputedStyle(el("departmentAdmin")).display === "none", "role");
                input("directoryKind", "EXTERNAL", "change");
                check(!has("members", "Alpha") && has("members", "Beta"), "member-filter");
                el("clear").click();
                await waitForDirectory();
                check(has("members", "Alpha"), "member-reset");
            } else if (mode === "policies") {
                check(!el("saveRtc").disabled && !el("saveMeeting").disabled && !el("saveDocuments").disabled, "policy-ready");
                el("saveRtc").click();
                check(has("feedbackRtc", "没有需要保存"), "unchanged");
                input("meetingCapacity", "501");
                el("saveMeeting").click();
                check(has("feedbackMeeting", "500"), "number-range");
                input("docRetention", "100");
                el("saveDocuments").click();
                check(events.confirms === 1 && el("docRetention").value === "100", "cancel-policy");
            } else if (mode === "integrations") {
                const panel = el("integrationPanel");
                check(!events.integrations && getComputedStyle(panel).display !== "none", "manual-only");
                panel.open = true;
                for (let i = 0; i < 20 && !has("integrationRows", "短信验证码"); i++) await tick();
                check(events.integrations === 1 && has("integrationRows", "外部 Office"), "config-load");
                check(!has("integrationRows", "must-not-display"), "no-raw-detail");
                el("integrationPending").click();
                check(!has("integrationRows", "短信验证码") && has("integrationRows", "Office"), "pending");
                el("integrationRefresh").click();
                el("integrationRefresh").click();
                for (let i = 0; i < 20 && !has("integrationSummary", "权限"); i++) await tick();
                check(events.integrations === 2 && has("integrationSummary", "权限") &&
                    el("integrationRows").childElementCount === 0, "forbidden-clear");
                el("integrationRefresh").click();
                for (let i = 0; i < 20 && !has("integrationRows", "Office"); i++) await tick();
                check(has("integrationRows", "Office"), "retry-config");
            } else if (mode === "operations") {
                check(getComputedStyle(el("integrationPanel")).display === "none" && !events.integrations, "untrusted");
                check(has("alerts", "Alpha") && has("alerts", "Beta"), "alert-list");
                input("alertSearch", "beta");
                check(!has("alerts", "Alpha") && has("alerts", "Beta"), "alert-search");
                check(!el("alerts").querySelector("button"), "auditor-only");
            } else if (mode === "delivery") {
                check(has("deliveries", "Alpha") && has("deliveries", "Beta"), "delivery-list");
                input("deliveryQuery", "alpha");
                check(has("deliveries", "Alpha") && !has("deliveries", "Beta"), "delivery-search");
                const details = el("deliveries").querySelector("details");
                details.querySelector("summary").click();
                check(details.open, "attempts");
                el("deliveries").querySelector("button.danger").click();
                check(events.confirms === 1, "cancel-replay");
                el("resetDelivery").click();
                await tick();
                check(has("deliveries", "Beta"), "delivery-reset");
            } else throw new Error("mode");
            sessionStorage.removeItem("haochatSession");
            window.dispatchEvent(new Event("focus"));
            check(el("adminSessionEnded") && getComputedStyle(document.querySelector("main")).display === "none",
                "account-change");
            check(el("identity").textContent === "", "identity-cleared");
            if (mode === "integrations") check(!el("integrationRows").childElementCount, "clear-config");
        }
        check(!events.writes && !events.errors, "unexpected-side-effect");
    } catch (error) {
        result = String(error.message).replace(/[^a-zA-Z0-9 -]/g, "").slice(0, 70);
    }
    document.documentElement.setAttribute("data-verdict", result);
}

const routes = new Map();
routes.set("/assets/haochat-design.css", await readFile(new URL("assets/haochat-design.css", root), "utf8"));
for (const name of ["organization", "governance", "open-platform"]) {
    const html = await readFile(new URL("admin/" + name + ".html", root), "utf8");
    for (const [, script] of html.matchAll(/<script src="(\/assets\/[a-z-]+\.js)"><\/script>/g)) {
        routes.set(script, await readFile(new URL(script.slice(1), root), "utf8"));
    }
    routes.set("/" + name, html.replace("<head>", "<head><script>(" + fixtures.toString() + ")()</script>")
        .replace("</body>", "<script>(" + probe.toString() + ")()</script></body>"));
}
const server = createServer((req, res) => {
    const path = req.url.split("?")[0];
    if (!routes.has(path) || req.method !== "GET") return res.writeHead(404).end();
    res.writeHead(200, {
        "Content-Type": (path.endsWith(".js") ? "application/javascript" : path.endsWith(".css") ? "text/css" : "text/html") + "; charset=utf-8",
        "Content-Security-Policy": "default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; connect-src 'none'"
    });
    res.end(routes.get(path));
});
await new Promise(resolve => server.listen(0, "127.0.0.1", resolve));
try {
    for (const [page, mode] of [
        ["organization", "anonymous"], ["governance", "anonymous"], ["open-platform", "anonymous"],
        ["organization", "directory"], ["governance", "denied"], ["governance", "operations"], ["governance", "policies"],
        ["governance", "integrations"], ["open-platform", "delivery"]
    ]) {
        await test(page + " " + mode, async () => {
            const profile = await mkdtemp(join(temp, "hc-browser-"));
            try {
                const {stdout} = await promisify(execFile)(binary, [
                    "--headless", "--disable-gpu", "--disable-background-networking", "--no-first-run",
                    "--no-default-browser-check", "--disable-extensions", "--disable-sync",
                    "--user-data-dir=" + profile, "--virtual-time-budget=5000", "--dump-dom",
                    "http://127.0.0.1:" + server.address().port + "/" + page + "?domain=" +
                        (mode === "policies" ? "enterprise" : "operations") + "&mode=" + mode
                ], {windowsHide: true, timeout: 60000, maxBuffer: 2000000,
                    env: {...process.env, TMP: profile, TEMP: profile}});
                assert.equal(stdout.match(/<html[^>]* data-verdict="([^"]+)"/)?.[1], "passed");
            } finally {
                assert.equal(resolve(profile, ".."), temp);
                await rm(profile, {recursive: true, force: true, maxRetries: 5, retryDelay: 250});
            }
        });
    }
} finally {
    server.close();
}
