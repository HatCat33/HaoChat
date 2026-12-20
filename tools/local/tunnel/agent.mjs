import { spawn, spawnSync } from "node:child_process";
import { isAbsolute } from "node:path";
import { createInterface } from "node:readline";
import { once } from "node:events";

export function parseOptions(args) {
    const [action = "check", port = "8080"] = args;
    if (args.length > 2 || !["check", "start"].includes(action) || !["8080", "18080"].includes(port)) return null;
    return {action, port: Number(port)};
}

export function checkAgent(binary) {
    if (!isAbsolute(binary) || !binary.toLowerCase().endsWith("ngrok.exe")) return false;
    const result = spawnSync(binary, ["config", "check"], {stdio: "ignore", windowsHide: true, timeout: 8000});
    return result.status === 0;
}

export function tunnelAddress(line) {
    if (line.length > 8192) return null;
    try {
        const event = JSON.parse(line);
        if (event.msg !== "started tunnel" || typeof event.url !== "string") return null;
        const address = new URL(event.url);
        return address.protocol === "https:" && address.hostname.includes(".") &&
            [address.origin, address.origin + "/"].includes(event.url) ? address.origin : null;
    } catch { return null; }
}

// Do not persist or forward raw agent output. Stop only this owned child.
export function launch(binary, relayPort, onReady, spawnChild = spawn) {
    const child = spawnChild(binary, ["http", `http://127.0.0.1:${relayPort}`, "--inspect=false",
        "--log=stdout", "--log-format=json"], {stdio: ["ignore", "pipe", "ignore"], windowsHide: true});
    let ready = false;
    let stopping = false;
    function stop() {
        if (stopping) return;
        stopping = true;
        if (child.exitCode === null && child.signalCode === null) child.kill();
    }
    const timeout = setTimeout(stop, 45000);
    const lines = createInterface({input: child.stdout});
    lines.on("line", line => {
        if (ready || stopping) return;
        const address = tunnelAddress(line);
        if (!address) return;
        clearTimeout(timeout);
        ready = true;
        onReady(address);
    });
    const done = once(child, "close").then(() => ready && stopping, () => false).finally(() => {
        clearTimeout(timeout);
        lines.close();
    });
    return {stop, done};
}
