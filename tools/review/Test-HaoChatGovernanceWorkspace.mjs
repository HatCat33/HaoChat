import {test} from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import {runInNewContext, Script} from "node:vm";

const read = name => readFileSync(new URL("../../src/main/resources/static/" + name, import.meta.url), "utf8");
const html = read("admin/governance.html");
const source = read("assets/governance-workspace.js");

class Element {
    value = "";
    children = [];
    append(...items) { this.children.push(...items); }
    replaceChildren() { this.children = []; }
}

function harness() {
    const elements = new Map([...html.matchAll(/id="([^"]+)"/g)].map(match => [match[1], new Element()]));
    const $ = id => elements.get(id);
    $("roleCode").value = "OPERATIONS";
    for (const id of ["roleFilter", "alertSeverity", "alertStatus"]) $(id).value = "ALL";
    $("roleReason").value = "轮岗";
    const context = {document: {createElement: () => new Element()}, URLSearchParams};
    runInNewContext(source, context);
    const requests = [], messages = [], confirmations = [];
    const state = {token: Symbol(), me: {id: "self"}, access: {platformOperator: true, securityAuditor: true}};
    const login = {accessToken: state.token};
    const choice = {allow: true};
    const workspace = context.createGovernanceWorkspace({
        $, state, session: () => login,
        api: (url, options) => new Promise((resolve, reject) => requests.push({url, options, resolve, reject})),
        notice: text => messages.push(text), row: (title, detail, badge, buttons = []) => ({title, detail, badge, buttons}),
        option: (element, value) => element.append(value), action: (label, click) => ({label, click}),
        prompt: () => "已核对", confirm: text => { confirmations.push(text); return choice.allow; }
    });
    return {...workspace, $, requests, state, messages, confirmations, login, choice};
}

const user = {id: "p", username: "zhou", displayName: "周", roles: [], tenantId: "a", tenantName: "甲", tenantCode: "A"};
const alert = {id: "r", title: "设备变更", severity: "HIGH", type: "DEVICE", status: "OPEN", occurrenceCount: 2};

test("page loads workspace first and inline script parses", () => {
    assert.match(html, /src="\/assets\/governance-workspace.js"/);
    new Script(html.split("<script>")[1].split("</script>")[0]);
});

test("tenant switch ignores a late list, including rows outside the selected tenant", async () => {
    const h = harness();
    h.$("roleTenant").value = "b";
    const old = h.loadGovernanceUsers();
    h.$("roleTenant").value = "a";
    const current = h.loadGovernanceUsers();
    h.requests[1].resolve([user, {...user, tenantId: "b"}]);
    await current;
    h.requests[0].resolve([{...user, displayName: "旧"}]);
    await old;
    assert.deepEqual(h.$("governanceUsers").children.map(row => row.title), ["周（zhou）"]);
});

test("self has no action and stale role listener cannot write", async () => {
    const h = harness();
    const pending = h.loadGovernanceUsers();
    h.requests[0].resolve([user, {...user, id: "self"}]);
    await pending;
    const [peer, self] = h.$("governanceUsers").children;
    assert.equal(self.buttons.length, 0);
    h.$("roleCode").value = "PLATFORM_OPERATOR";
    await peer.buttons[0].click();
    assert.equal(h.requests.length, 1);
});

test("governance confirmation cancellation and invalid date issue no write", async () => {
    const h = harness();
    const pending = h.loadGovernanceUsers();
    h.requests[0].resolve([user]);
    await pending;
    const button = h.$("governanceUsers").children[0].buttons[0];
    h.choice.allow = false;
    await button.click();
    assert.match(h.confirmations[0], /甲（A）/);
    assert.match(h.confirmations[0], /@zhou/);
    h.choice.allow = true;
    h.$("roleExpires").value = "invalid";
    await button.click();
    assert.equal(h.requests.length, 1);
});

test("double click sends once and failed refresh retains successful receipt", async () => {
    const h = harness();
    const pending = h.loadGovernanceUsers();
    h.requests[0].resolve([user]);
    await pending;
    const button = h.$("governanceUsers").children[0].buttons[0];
    const writing = button.click();
    await button.click();
    assert.equal(h.requests.length, 2);
    assert.equal(h.requests[1].options.method, "PUT");
    h.requests[1].resolve({});
    await new Promise(resolve => setImmediate(resolve));
    h.requests[2].reject(new Error());
    await writing;
    assert.match(h.messages.at(-1), /已更新.*勿重复/);
    assert.equal(h.$("governanceUsers").children.length, 0);
});

test("investigating has only close, status filtering and cancellation are local", async () => {
    const h = harness();
    const work = h.loadAlerts();
    h.requests[0].resolve([alert, {...alert, status: "INVESTIGATING"}]);
    await work;
    h.$("alertStatus").value = "INVESTIGATING";
    h.$("alertStatus").onchange();
    assert.equal(h.$("alerts").children.length, 1);
    const actions = h.$("alerts").children[0].buttons;
    assert.equal(actions.length, 1);
    assert.equal(actions[0].label, "关闭告警");
    h.choice.allow = false;
    await actions[0].click();
    assert.equal(h.requests.length, 1);
});

test("read-only operations does not receive resolution buttons", async () => {
    const h = harness();
    h.state.access = {operations: true};
    const work = h.loadAlerts();
    h.requests[0].resolve([alert]);
    await work;
    assert.equal(h.$("alerts").children[0].buttons.length, 0);
});

test("edited audit criteria and changed login discard late responses", async () => {
    const h = harness();
    const work = h.searchAudit();
    h.$("auditType").oninput();
    h.requests[0].resolve([{eventType: "old"}]);
    await work;
    assert.equal(h.$("audits").children.length, 0);
    const roles = h.loadGovernanceUsers();
    h.login.accessToken = Symbol();
    h.requests[1].resolve([user]);
    await roles;
    assert.equal(h.$("governanceUsers").children.length, 0);
});
