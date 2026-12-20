import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { runInNewContext } from "node:vm";

const source = readFileSync(new URL("../../src/main/resources/static/assets/enterprise-policy.js", import.meta.url), "utf8");
const original = {enabled: false, maxParticipants: 10, updatedAt: "first"};

function setup() {
    const events = {confirmed: true, active: true, prompts: [], writes: [], reads: 0, reloads: 0, remote: original};
    const inputs = {
        enabled: {type: "checkbox"},
        capacity: {type: "number", min: "2", max: "500",
            get value() { return this.raw ?? ""; },
            set value(value) { this.raw = String(value); },
            checkValidity() {
            return Number.isInteger(+this.value) && +this.value >= 2 && +this.value <= 500;
        }, focus() { events.focused = true; }},
        saveMeeting: {}, reloadMeeting: {}, feedbackMeeting: {}
    };
    const factory = runInNewContext(source + "\nenterprisePolicy", {
        confirm: message => { events.prompts.push(message); return events.confirmed; }
    });
    const controller = factory({
        id: "Meeting", title: "会议", get: id => inputs[id], active: () => events.active,
        risk: "需要授权", method: "PUT", path: "/fixture", confirmation: "CONFIRM_MEETING_POLICY_CHANGE",
        fields: [["enabled", "enabled", "会议"], ["capacity", "maxParticipants", "上限"]],
        api: async (path, options) => {
            assert.equal(path, "/fixture");
            if (!options) { events.reads++; return events.remote; }
            events.writes.push(options);
            if (events.failWrite) throw new Error("timeout");
            events.remote = JSON.parse(options.body);
        },
        reload: async () => {
            events.reloads++;
            if (events.failReload) throw new Error("offline");
            controller.accept(events.remote);
        }
    });
    return {inputs, events, controller, save: inputs.saveMeeting.onclick, reset: inputs.reloadMeeting.onclick};
}

test("loading and unchanged values cannot write", async () => {
    const {inputs, events, controller, save} = setup();
    assert.ok(inputs.saveMeeting.disabled);
    await save();
    await controller.start();
    await save();
    assert.equal(events.prompts.length, 0);
    assert.equal(events.reads, 0);
    assert.equal(events.writes.length, 0);
});

test("cancel shows only changed fields and no transport", async () => {
    const {inputs, events, controller, save} = setup();
    controller.accept(original);
    inputs.enabled.checked = true;
    events.confirmed = false;
    await save();
    assert.match(events.prompts[0], /关闭 → 开启/);
    assert.doesNotMatch(events.prompts[0], /上限/);
    assert.equal(events.reads, 0);
    assert.equal(events.writes.length, 0);
});

test("numbers reject blank, fractional and out-of-policy values", async () => {
    const {inputs, events, controller, save} = setup();
    controller.accept(original);
    for (const value of ["", "1", "501", "2.5"]) {
        inputs.capacity.value = value;
        await save();
        assert.ok(events.focused);
    }
    assert.equal(events.prompts.length, 0);
});

test("remote version or value change requires manual reload", async () => {
    for (const changed of [{updatedAt: "next"}, {enabled: true}]) {
        const {inputs, events, controller, save, reset} = setup();
        controller.accept(original);
        inputs.capacity.value = "30";
        events.remote = {...original, ...changed};
        await save();
        assert.ok(inputs.saveMeeting.disabled);
        assert.equal(events.writes.length, 0);
        await reset();
        assert.equal(inputs.capacity.value, "10");
        assert.equal(inputs.saveMeeting.disabled, false);
    }
});

test("two clicks generate one write with the original command and a readback", async () => {
    const {inputs, events, controller, save} = setup();
    controller.accept(original);
    inputs.capacity.value = "500";
    await Promise.all([save(), save()]);
    assert.equal(events.writes.length, 1);
    assert.equal(events.writes[0].method, "PUT");
    assert.deepEqual(JSON.parse(events.writes[0].body), {
        enabled: false, maxParticipants: 500, confirmation: "CONFIRM_MEETING_POLICY_CHANGE"
    });
    assert.equal(events.reloads, 1);
});

test("account change while checking the snapshot suppresses writes", async () => {
    const {inputs, events, controller, save} = setup();
    controller.accept(original);
    inputs.capacity.value = "15";
    const pending = save();
    events.active = false;
    await pending;
    assert.equal(events.writes.length, 0);
});

test("unknown commit and failed readback both block immediate replay", async () => {
    for (const failure of ["failWrite", "failReload"]) {
        const {inputs, events, controller, save} = setup();
        controller.accept(original);
        events[failure] = true;
        inputs.capacity.value = "15";
        await save();
        await save();
        assert.equal(events.writes.length, 1);
        assert.match(inputs.feedbackMeeting.textContent, failure === "failWrite" ? /未确认/ : /已受理/);
        assert.ok(inputs.saveMeeting.disabled);
    }
});

test("failed startup leaves explicit retry available", async () => {
    const {inputs, events, controller, reset} = setup();
    events.failReload = true;
    await assert.rejects(controller.start(), /offline/);
    assert.ok(inputs.saveMeeting.disabled);
    assert.equal(inputs.reloadMeeting.disabled, false);
    events.failReload = false;
    await reset();
    assert.equal(inputs.saveMeeting.disabled, false);
});
