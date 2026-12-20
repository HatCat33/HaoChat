import assert from "node:assert/strict";
import test from "node:test";
import { createServer, request } from "node:http";
import { randomBytes } from "node:crypto";
import { once } from "node:events";
import { openRelay, confirmBackend } from "./relay.mjs";
import { allowedHttp, allowedChat } from "./policy.mjs";

function throughTls(url, options = {}) {
    return fetch(url, {...options, headers: {"x-forwarded-proto": "https", ...options.headers}});
}

async function fixture(t, recheckMs) {
    const state = {calls: 0, mode: "ok"};
    const app = createServer(async (req, res) => {
        let text = "";
        for await (const chunk of req) text += chunk;
        if (req.headers["x-haochat-tunnel-check"]) {
            if (state.mode !== "closed") res.setHeader("X-HaoChat-Tunnel-Check", "mobile-test-v1");
            if (state.mode !== "missing-id") res.setHeader("X-Request-Id", req.headers["x-request-id"]);
            return res.end(state.mode === "wrong-body" ? "{}" : text);
        }
        state.calls++;
        state.headers = req.headers;
        state.url = req.url;
        if (state.mode === "redirect") res.writeHead(302, {location: "/admin"});
        else res.writeHead(200, {"set-cookie": "synthetic=true", "x-request-id": "trace"});
        res.end(text || "ok");
    });
    app.on("upgrade", (req, socket) => {
        state.calls++;
        socket.on("error", () => socket.destroy());
        socket.write("HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: websocket\r\n" +
            `Sec-WebSocket-Accept: ${randomBytes(20).toString("base64")}\r\n\r\n`);
        socket.pipe(socket);
    });
    app.listen(0, "127.0.0.1");
    await once(app, "listening");
    state.port = app.address().port;
    const relay = await openRelay(state.port, recheckMs);
    state.base = `http://127.0.0.1:${relay.port}`;
    t.after(() => { relay.close(); app.close(); });
    return state;
}

test("mobile routes only, including uploads, search and ticket creation", () => {
    for (const path of ["identity/login", "messaging/realtime-ticket", "files", "documents", "groups/search?q=%E7%BE%A4"]) {
        assert.ok(allowedHttp("POST", "/api/v1/" + path));
    }
    for (const path of ["/admin", "/actuator/health", "/ws/chat", "/api/v1/identity/bootstrap",
        "/api/v1/admin/access", "/api/v1/identity/admin", "/api/v1/identity/lifecycle", "/api/v1/open-platform/token",
        "/api/v1/organization/roles", "/api/v1/files//x", "/api/v1/groups/../admin", "/api/v1/unknown"]) {
        assert.equal(allowedHttp("GET", path), false);
    }
    assert.equal(allowedHttp("PATCH", "/api/v1/organization/directory"), false);
});

test("backend must opt in on every request", async t => {
    const state = await fixture(t);
    assert.ok(await confirmBackend(state.port));
    for (const mode of ["closed", "missing-id", "wrong-body"]) {
        state.mode = mode;
        assert.equal((await throughTls(state.base + "/api/v1/identity/me")).status, 503);
    }
    assert.equal(state.calls, 0);
});

test("API streams body with controlled request and response metadata", async t => {
    const state = await fixture(t);
    const body = "测试消息".repeat(3000);
    const path = "/api/v1/messaging/conversations/demo?limit=1";
    const res = await throughTls(state.base + path, {method: "POST", body, headers: {
        "x-forwarded-for": "invalid", "x-haochat-device-id": "demo", cookie: "test=1",
        "x-haochat-tunnel-check": "ignore"
    }});
    assert.equal(await res.text(), body);
    assert.equal(state.url, path);
    assert.equal(state.headers["x-haochat-device-id"], "demo");
    for (const field of ["cookie", "x-forwarded-for", "x-haochat-tunnel-check"]) assert.equal(state.headers[field], undefined);
    assert.equal(res.headers.get("cache-control"), "no-store");
    assert.equal(res.headers.get("set-cookie"), null);
    assert.equal(res.headers.get("x-request-id"), "trace");
});

test("browser, management and redirects are not forwarded", async t => {
    const state = await fixture(t);
    assert.equal((await throughTls(state.base + "/admin")).status, 404);
    const url = state.base + "/api/v1/identity/me";
    assert.equal((await fetch(url)).status, 404);
    assert.equal((await throughTls(url, {headers: {"x-forwarded-proto": "http"}})).status, 404);
    assert.equal((await throughTls(url, {headers: {origin: "https://example.invalid"}})).status, 404);
    assert.equal(state.calls, 0);
    state.mode = "redirect";
    assert.equal((await throughTls(url)).status, 502);
    assert.equal(state.calls, 1);
});

test("chat upgrades require the single mobile ticket field", async t => {
    const state = await fixture(t);
    const path = "/ws/chat?ticket=" + randomBytes(32).toString("base64url");
    const headers = {"x-forwarded-proto": "https", upgrade: "websocket", connection: "Upgrade", "sec-websocket-version": "13",
        "sec-websocket-key": randomBytes(16).toString("base64")};
    assert.equal(allowedChat({url: path + "&extra=0", headers, method: "GET"}), false);
    assert.equal(allowedChat({url: "/ws/chat", headers, method: "GET"}), false);
    const handshake = request(state.base + path, {headers, signal: AbortSignal.timeout(4000)});
    handshake.end();
    const [response, socket] = await once(handshake, "upgrade");
    t.after(() => socket.destroy());
    assert.equal(response.statusCode, 101);
    socket.write("fixture");
    assert.equal((await once(socket, "data"))[0].toString(), "fixture");
    assert.equal(state.calls, 1);
});

test("active chat closes when eligibility is revoked, new connections can recover", async t => {
    const state = await fixture(t, 100);
    async function connect() {
        const req = request(state.base + "/ws/chat?ticket=" + randomBytes(32).toString("base64url"), {
            headers: {"x-forwarded-proto": "https", upgrade: "websocket", connection: "Upgrade",
                "sec-websocket-version": "13", "sec-websocket-key": randomBytes(16).toString("base64")}
        });
        req.end();
        const [, socket] = await once(req, "upgrade", {signal: AbortSignal.timeout(4000)});
        t.after(() => socket.destroy());
        socket.resume();
        return socket;
    }
    const sockets = await Promise.all([connect(), connect()]);
    state.mode = "closed";
    await Promise.all(sockets.map(s => once(s, "close", {signal: AbortSignal.timeout(4000)})));
    state.mode = "ok";
    const restored = await connect();
    restored.write("restored");
    assert.equal((await once(restored, "data", {signal: AbortSignal.timeout(4000)}))[0].toString(), "restored");
});

test("mobile document catalog can read all four lists while space management stays closed", async t => {
    const state = await fixture(t);
    const url = state.base + "/api/v1/";
    const spaces = "organization/business-spaces";
    const catalog = await Promise.all(["documents/folders", "documents/templates", "groups", spaces]
        .map(path => throughTls(url + path)));
    for (const result of catalog) assert.equal(await result.text(), "ok");
    for (const method of ["POST", "PUT", "PATCH", "DELETE"]) {
        assert.equal((await throughTls(url + spaces, {method})).status, 404);
    }
    for (const path of [spaces + "/id", spaces + "/id/join-requests", spaces + "/id/members/me",
        "identity/invitations/example", "admin/access"]) {
        assert.equal((await throughTls(url + path)).status, 404);
    }
    assert.equal(state.calls, 4);
});
