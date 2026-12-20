import {test} from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import {runInNewContext, Script} from "node:vm";

const read = name => readFileSync(new URL("../../src/main/resources/static/" + name, import.meta.url), "utf8");
const html = read("admin/organization.html");
const source = read("assets/organization-directory.js");
const member = {id: "u", username: "zhou", displayName: "周", memberType: "INTERNAL"};
class Element {
    value = "";
    children = [];
    elements = [];
    get options() { return this.children; }
    append(...items) { this.children.push(...items); }
    replaceChildren(...items) { this.children = items; }
    showModal() { this.open = true; }
    close() { this.open = false; }
}
class Option { constructor(label, value) { this.label = label; this.value = value; } }

function harness() {
    const elements = new Map([...html.matchAll(/id="([^"]+)"/g)].map(match => [match[1], new Element()]));
    const get = id => elements.get(id);
    const context = {document: {createElement: () => new Element()}, URLSearchParams, Option};
    runInNewContext(source, context);
    const requests = [], errors = [];
    const state = {token: Symbol(), me: {tenantName: "示例"}, administrator: true};
    const login = {accessToken: state.token}, confirmation = {allow: true};
    const directory = context.createOrganizationDirectory({
        get, state, session: () => login, text: (_, value) => Object.assign(new Element(), {textContent: value}),
        api: (url, options) => new Promise((resolve, reject) => requests.push({url, options, resolve, reject})),
        clearError: () => {}, showError: error => errors.push(error), confirm: () => confirmation.allow
    });
    const initial = () => directory.acceptRefresh(directory.beginRefresh(), [], [member]);
    const button = () => get("members").children[0].children[5].children[0];
    const apply = () => get("memberChange").onsubmit({preventDefault() {}});
    return {...directory, get, state, requests, errors, login, confirmation, initial, button, apply};
}

test("organization page script parses, accessible form and dialog exist", () => {
    new Script(html.split("<script>")[1].split("</script>")[0]);
    assert.match(html, /dialog id="memberEditor"/);
    assert.match(html, /assets\/organization-directory.js/);
});

test("department and keyword are composed, clear wins over a delayed response", async () => {
    const h = harness();
    h.get("directoryDepartment").value = "unit";
    h.get("keyword").value = "A B";
    const old = h.search();
    assert.match(h.requests[0].url, /departmentId=unit&keyword=A\+B/);
    const cleared = h.get("clear").onclick();
    h.requests[1].resolve([]);
    await cleared;
    h.requests[0].resolve([member]);
    await old;
    assert.equal(h.get("members").children.length, 0);
    assert.equal(h.get("keyword").value, "");
});

test("readonly directory does not create management controls", () => {
    const h = harness();
    h.state.administrator = false;
    h.initial();
    assert.equal(h.button(), undefined);
});

test("cancel and changed login do not submit", async () => {
    const h = harness();
    h.initial();
    h.button().onclick();
    h.get("memberKind").value = "VISITOR";
    h.confirmation.allow = false;
    await h.apply();
    assert.equal(h.requests.length, 0);
    h.confirmation.allow = true;
    h.login.accessToken = Symbol();
    await h.apply();
    assert.equal(h.requests.length, 0);
});

test("form reset and filter edits invalidate old actions", async () => {
    const h = harness();
    h.initial();
    const button = h.button();
    button.onclick();
    h.get("memberCancel").onclick();
    h.get("keyword").oninput();
    button.onclick();
    assert.equal(h.get("memberEditor").open, false);
    await h.apply();
    assert.equal(h.requests.length, 0);
});

test("write once even on double submit, failed reload preserves receipt", async () => {
    const h = harness();
    h.initial();
    h.button().onclick();
    h.get("memberKind").value = "EXTERNAL";
    h.get("memberOrg").value = " 服务商 ";
    const save = h.apply();
    await h.apply();
    assert.equal(h.requests.length, 1);
    assert.deepEqual(JSON.parse(h.requests[0].options.body), {memberType: "EXTERNAL", externalOrganization: "服务商"});
    h.requests[0].resolve({});
    await new Promise(resolve => setImmediate(resolve));
    h.requests[1].reject(new Error());
    await save;
    assert.match(h.get("directoryStatus").textContent, /已更新.*读取失败/);
    assert.equal(h.get("members").children.length, 0);
});

test("changed directory visibility clears old member rows", () => {
    const h = harness();
    h.initial();
    h.get("directoryDepartment").value = "removed";
    h.acceptRefresh(h.beginRefresh(), [], [member]);
    assert.equal(h.get("members").children.length, 0);
    assert.match(h.get("directoryStatus").textContent, /不可见/);
});
