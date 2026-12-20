import { EventEmitter } from "node:events";
import { PassThrough } from "node:stream";
import assert from "node:assert/strict";
import test from "node:test";
import { parseOptions, tunnelAddress, launch } from "./agent.mjs";

test("defaults to a check, never accepts a remote target or extra flags", () => {
    assert.deepEqual(parseOptions([]), {action: "check", port: 8080});
    assert.deepEqual(parseOptions(["start", "18080"]), {action: "start", port: 18080});
    for (const args of [["start", "5432"], ["run"], ["start", "8080", "--inspect"], ["start", "example.test"]]) {
        assert.equal(parseOptions(args), null);
    }
});

test("only display the HTTPS origin from the expected agent event", () => {
    const log = url => JSON.stringify({msg: "started tunnel", url});
    assert.equal(tunnelAddress(log("https://example.test/")), "https://example.test");
    for (const url of ["http://example.test", "https://example.test/private", "https://example.test?q=1",
        "https://alice@example.test", "not a URL"]) assert.equal(tunnelAddress(log(url)), null);
    assert.equal(tunnelAddress("not a log"), null);
    assert.equal(tunnelAddress(JSON.stringify({msg: "other", url: "https://example.test"})), null);
});

function child() {
    const process = new EventEmitter();
    process.stdout = new PassThrough();
    process.exitCode = process.signalCode = null;
    process.stops = 0;
    process.kill = () => { process.stops++; process.emit("close"); };
    return process;
}

test("two independent launchers own separate processes and only one receives stop", async () => {
    const one = child(), two = child(), addresses = [];
    function fakeSpawn(name, args, options) {
        assert.equal(name, "ngrok.exe");
        assert.equal(args[1], "http://127.0.0.1:19234");
        assert.ok(args.includes("--inspect=false"));
        assert.equal(options.stdio[2], "ignore");
        return one;
    }
    const running = launch("ngrok.exe", 19234, address => addresses.push(address), fakeSpawn);
    const other = launch("ngrok.exe", 20234, () => {}, () => two);
    one.stdout.write('unrelated\n{"msg":"started tunnel","url":"https://team.test"}\n');
    running.stop();
    running.stop();
    assert.equal(await running.done, true);
    assert.deepEqual(addresses, ["https://team.test"]);
    assert.equal(one.stops, 1);
    assert.equal(two.stops, 0);
    two.emit("close");
    assert.equal(await other.done, false);
});
