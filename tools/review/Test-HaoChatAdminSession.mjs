import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { runInNewContext } from "node:vm";

const root = new URL("../../src/main/resources/static/", import.meta.url);
const source = readFileSync(new URL("assets/admin-session.js", root), "utf8");
const adminRequests = runInNewContext(source + "\nadminRequests", {AbortController});

function fixture(send) {
    const state = {token: "synthetic-only"};
    const current = {accessToken: state.token};
    let count = 0;
    const guard = adminRequests({state, session: () => current, send, invalidate() { count++; }});
    return {...guard, state, login: current, invalidations: () => count};
}

test("all administration pages load the shared guard before page scripts", () => {
    for (const name of ["organization", "governance", "open-platform"]) {
        const html = readFileSync(new URL("admin/" + name + ".html", root), "utf8");
        const guard = html.indexOf("/assets/admin-session.js");
        assert.ok(guard > 0 && guard < html.indexOf("bindAdminPage(state, session)"));
        assert.doesNotMatch(html, /fetch\s*\(/);
    }
});

test("account replacement before submit prevents transport", async () => {
    let calls = 0;
    const guard = fixture(() => calls++);
    guard.login.accessToken = "replacement";
    await assert.rejects(guard.api("/example", {method: "POST"}), /登录状态/);
    assert.equal(calls, 0);
    assert.equal(guard.state.token, null);
    assert.equal(guard.invalidations(), 1);
});

test("a late response after login changes is discarded before parsing", async () => {
    let parsed = false;
    const guard = fixture(async () => {
        guard.login.accessToken = null;
        return {ok: true, status: 200, json() { parsed = true; }};
    });
    await assert.rejects(guard.api("/example"), /登录状态/);
    assert.equal(parsed, false);
});

test("parsed information cannot cross accounts", async () => {
    const guard = fixture(async () => ({ok: true, status: 200, async json() {
        guard.login.accessToken = "replacement";
        return {id: "old"};
    }}));
    await assert.rejects(guard.api("/example"), /登录状态/);
    assert.equal(guard.invalidations(), 1);
});

test("unauthorized response ends all pending reads without retrying the mutation", async () => {
    let calls = 0;
    const guard = fixture(async (path, options) => {
        calls++;
        if (path === "/list") return new Promise((_, reject) => {
            options.signal.addEventListener("abort", () => reject(new Error("cancelled")));
        });
        return new Response(null, {status: 401});
    });
    const pending = assert.rejects(guard.api("/list"), /cancelled/);
    await assert.rejects(guard.api("/example", {method: "POST"}), /登录状态/);
    await pending;
    await assert.rejects(guard.api("/other"), /登录状态/);
    guard.stop();
    assert.equal(guard.current(), false);
    assert.equal(guard.invalidations(), 1);
    assert.equal(calls, 2);
});

test("permission denial remains a business failure and does not log out other work", async () => {
    const guard = fixture(async () => Response.json({message: "范围受限"}, {status: 403}));
    await assert.rejects(guard.api("/example"), /范围受限/);
    assert.equal(guard.invalidations(), 0);
});

test("normal reads and empty responses preserve the existing contract", async () => {
    const guard = fixture(async (path, options) => {
        assert.equal(options.cache, "no-store");
        assert.equal(options.signal.aborted, false);
        return path === "/empty" ? new Response(null, {status: 204}) : Response.json([{name: "fixture"}]);
    });
    assert.equal(await guard.api("/empty"), null);
    assert.deepEqual(await guard.api("/list"), [{name: "fixture"}]);
});

test("invalid successful JSON never reports a completed write", async () => {
    const guard = fixture(async () => new Response("invalid"));
    await assert.rejects(guard.api("/example", {method: "PUT"}), /核实操作结果/);
});
