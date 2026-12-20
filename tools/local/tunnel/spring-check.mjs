// Opt-in test companion for TunnelEchoIntegrationTest. Always loopback, never launches ngrok.
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { confirmBackend, openRelay } from "./relay.mjs";

const port = Number(process.argv[2]);
assert.ok(Number.isInteger(port) && port > 0 && port <= 65535);
assert.ok(await confirmBackend(port));
const relay = await openRelay(port);
const base = `http://127.0.0.1:${relay.port}`;
const headers = {"x-forwarded-proto": "https"};
const send = (path, options = {}) => fetch(base + path, {headers, ...options, redirect: "error",
    signal: AbortSignal.timeout(8000)});
try {
    const nonce = randomUUID();
    const body = JSON.stringify({message: nonce});
    const echo = await send("/api/v1/system/echo", {method: "POST", body, headers: {...headers,
        "content-type": "application/json", "x-request-id": nonce, "x-haochat-tunnel-check": "mobile-test-v1"}});
    assert.equal(echo.status, 200);
    assert.equal(echo.headers.get("x-request-id"), nonce);
    assert.equal(echo.headers.get("x-haochat-tunnel-check"), null);
    assert.equal(echo.headers.get("cache-control"), "no-store");
    assert.equal(await echo.text(), body);
    const me = await send("/api/v1/identity/me");
    assert.equal(me.status, 401);
    await me.body?.cancel();
    const lists = await Promise.all(["documents/folders", "documents/templates", "groups", "organization/business-spaces"]
        .map(path => send("/api/v1/" + path)));
    for (const list of lists) {
        assert.equal(list.status, 401);
        await list.body?.cancel();
    }
    const admin = await send("/api/v1/admin/operations/integrations");
    assert.equal(admin.status, 404);
    assert.equal(await admin.text(), "");
} finally {
    relay.close();
}
await assert.rejects(send("/api/v1/identity/me"));
console.log("Spring relay loopback PASS");
