import { createServer, request } from "node:http";
import { randomUUID } from "node:crypto";
import { pipeline } from "node:stream";
import { allowedHttp, allowedChat, selectHeaders, requestFields, responseFields } from "./policy.mjs";

const host = "127.0.0.1";
const marker = "mobile-test-v1";

export function confirmBackend(port) {
    const nonce = randomUUID();
    return new Promise(resolve => {
        const check = request({host, port, agent: false, method: "POST", path: "/api/v1/system/echo",
            signal: AbortSignal.timeout(4000), headers: {"content-type": "application/json",
                "x-request-id": nonce, "x-haochat-tunnel-check": marker}}, res => {
            let text = "";
            res.on("error", () => resolve(false));
            res.on("data", chunk => {
                text += chunk;
                if (text.length > 2048) res.destroy(new Error("Invalid echo"));
            });
            res.on("end", () => {
                try {
                    resolve(res.statusCode === 200 && res.headers["x-haochat-tunnel-check"] === marker &&
                        res.headers["x-request-id"] === nonce && JSON.parse(text).message === nonce);
                } catch { resolve(false); }
            });
        });
        check.on("error", () => resolve(false));
        check.end(JSON.stringify({message: nonce}));
    });
}

function forward(port, req, res) {
    const fail = () => {
        if (res.headersSent) res.destroy();
        else if (!res.destroyed) res.writeHead(502).end();
    };
    const upstream = request({host, port, method: req.method, path: req.url, agent: false,
        headers: selectHeaders(req.headers, requestFields)}, reply => {
        if (reply.statusCode >= 300 && reply.statusCode < 400) {
            reply.destroy();
            return fail();
        }
        res.writeHead(reply.statusCode, {...selectHeaders(reply.headers, responseFields),
            "cache-control": "no-store", "x-content-type-options": "nosniff", "content-security-policy": "default-src 'none'"});
        pipeline(reply, res, () => {});
    });
    upstream.setTimeout(30000, () => upstream.destroy());
    upstream.on("error", fail);
    res.once("close", () => upstream.destroy());
    pipeline(req, upstream, error => { if (error) fail(); });
}

function upgrade(port, req, socket, head) {
    const handshake = request({host, port, method: "GET", path: req.url, agent: false, headers: {
        upgrade: "websocket", connection: "Upgrade", "sec-websocket-version": "13",
        "sec-websocket-key": req.headers["sec-websocket-key"]
    }});
    const reject = () => socket.destroy();
    handshake.on("error", reject);
    handshake.setTimeout(8000, () => handshake.destroy());
    handshake.on("response", res => { res.destroy(); reject(); });
    socket.once("close", () => handshake.destroy());
    handshake.on("upgrade", (response, peer, first) => {
        const accept = response.headers["sec-websocket-accept"];
        if (socket.destroyed || response.statusCode !== 101 || response.headers.upgrade?.toLowerCase() !== "websocket" ||
            !/^[a-zA-Z0-9+/]{27}=$/.test(accept ?? "")) {
            peer.destroy();
            return reject();
        }
        peer.setTimeout(0);
        socket.setTimeout(0);
        peer.on("error", reject).once("close", reject);
        socket.once("close", () => peer.destroy());
        socket.write("HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: websocket\r\n" +
            `Sec-WebSocket-Accept: ${accept}\r\n\r\n`);
        if (first.length) socket.write(first);
        if (head.length) peer.write(head);
        socket.pipe(peer).pipe(socket);
    });
    handshake.end();
}

export async function openRelay(port, recheckMs = 15000) {
    const chats = new Set();
    let pending = false;
    async function recheck() {
        if (pending || !chats.size) return;
        pending = true;
        try {
            if (await confirmBackend(port)) return;
        } catch {
            // Unavailable eligibility checks must close existing connections as well.
        } finally {
            pending = false;
        }
        for (const socket of chats) socket.destroy();
    }
    const peers = new Set();
    const server = createServer({headersTimeout: 10000, requestTimeout: 60000}, async (req, res) => {
        if (req.headers["x-forwarded-proto"] !== "https" || req.headers.origin !== undefined || !allowedHttp(req.method, req.url)) return res.writeHead(404).end();
        if (req.headers["transfer-encoding"] || Number(req.headers["content-length"]) > 11 * 1024 * 1024) {
            return res.writeHead(413).end();
        }
        if (!await confirmBackend(port)) return res.writeHead(503).end();
        if (!res.destroyed) forward(port, req, res);
    });
    server.maxConnections = 64;
    server.on("connection", socket => {
        peers.add(socket);
        socket.once("close", () => peers.delete(socket));
    });
    server.on("upgrade", async (req, socket, head) => {
        socket.on("error", () => socket.destroy());
        if (req.headers["x-forwarded-proto"] !== "https" || !allowedChat(req) || !await confirmBackend(port)) return socket.destroy();
        if (socket.destroyed) return;
        chats.add(socket);
        socket.once("close", () => chats.delete(socket));
        upgrade(port, req, socket, head);
    });
    await new Promise((resolve, reject) => server.once("error", reject).listen(0, host, resolve));
    const timer = setInterval(recheck, recheckMs);
    timer.unref();
    return {port: server.address().port, close() {
        clearInterval(timer);
        server.close();
        for (const socket of peers) socket.destroy();
    }};
}
