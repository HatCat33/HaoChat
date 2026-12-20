import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import {runInNewContext} from "node:vm";

const source = readFileSync(new URL("../../src/main/resources/static/assets/integration-status.js", import.meta.url), "utf8");
const {integrationRows, bindIntegrationStatus} = runInNewContext(source + "\n({integrationRows, bindIntegrationStatus})");
const email = {name: "EMAIL_CODE", status: "READY", code: "CONFIGURED", detail: "not-for-display"};

test("only allowlisted names and known state pairs render as declared", () => {
    const rows = integrationRows([email, {...email, name: "not-for-display"},
        {...email, name: "SMS_CODE", code: "DELIVERY_CONFIGURATION_INVALID"}]);
    assert.equal(rows.filter(row => row.declared).length, 1);
    assert.equal(rows[2].status, "配置不完整");
    assert.ok(!JSON.stringify(rows).includes("not-for-display"));
});

test("duplicate, malformed and unbounded lists do not silently become ready", () => {
    for (const bad of [[email, email], [null], [{}], null, new Array(65).fill(email)]) {
        assert.throws(() => integrationRows(bad));
    }
});

function fixture(access) {
    const nodes = {};
    const $ = key => nodes[key] ??= {children: [], classList: {remove() {}}, addEventListener() {},
        replaceChildren() { this.children = []; }, append(row) { this.children.push(row); }};
    const state = {domain: "operations", token: Symbol(), access};
    const login = {accessToken: state.token};
    const requests = [];
    bindIntegrationStatus({$, api: path => new Promise(resolve => requests.push({resolve, path})),
        row: title => title, state, session: () => login});
    return {login, requests, panel: $("integrationPanel"), list: $("integrationRows"), refresh: $("integrationRefresh")};
}

test("no automatic request for untrusted, absent role or auditor-only access", () => {
    for (const access of [{}, {operations: true}, {securityAuditor: true, trustedDevice: true}]) {
        const f = fixture(access);
        assert.equal(f.panel.ontoggle, undefined);
        assert.equal(f.requests.length, 0);
    }
});

test("a closed panel or an earlier identity cannot repopulate a refreshed view", async () => {
    const f = fixture({operations: true, trustedDevice: true});
    assert.equal(f.requests.length, 0);
    f.panel.open = true;
    const old = f.panel.ontoggle();
    f.panel.open = false;
    f.panel.ontoggle();
    f.panel.open = true;
    const current = f.panel.ontoggle();
    assert.equal(f.requests[1].path, "/api/v1/admin/operations/integrations");
    f.requests[1].resolve([email]);
    await current;
    f.requests[0].resolve([]);
    await old;
    assert.deepEqual(f.list.children, ["邮件验证码"]);
    const refresh = f.refresh.onclick();
    f.login.accessToken = Symbol();
    f.requests[2].resolve([email]);
    await refresh;
    assert.deepEqual(f.list.children, []);
});

test("Office setup states stay blocked and use only local text", () => {
    for (const [code, label] of [["OFFICE_CONFIGURATION_INVALID", "配置不完整"],
        ["OFFICE_ADAPTER_UNAVAILABLE", "适配器不受支持"], ["OFFICE_ADAPTER_PENDING", "已填参数，待接入"]]) {
        const [row] = integrationRows([{...email, name: "OFFICE", status: "BLOCKED", code}]);
        assert.equal(row.declared, false);
        assert.equal(row.status, label);
        assert.ok(!JSON.stringify(row).includes(email.detail));
    }
});
