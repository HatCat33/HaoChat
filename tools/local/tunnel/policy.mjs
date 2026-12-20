// The local mobile gateway is deliberately narrower than the full HaoChat server.
const roots = new Set(["documents", "files", "groups", "message-forwards", "notifications"]);
const sections = {
    identity: ["login", "login-policy", "logout", "refresh", "me", "devices", "device-challenges", "verification-logins"],
    messaging: ["conversations", "favorites", "search", "realtime-ticket"],
    approvals: ["instances", "tasks"],
    attendance: ["clock-records", "correction-requests", "leave-balances", "leave-requests", "results", "summary", "today"],
    rtc: ["calls", "meetings"]
};
const readOnly = new Set(["organization/directory", "organization/business-spaces", "organization/departments", "organization/positions",
    "attendance/leave-types", "attendance/request-policy", "approvals/definitions"]);

export function allowedHttp(method, url) {
    if (!["GET", "POST", "PUT", "PATCH", "DELETE"].includes(method) || url.length > 8192) return false;
    const [path] = url.split("?", 1);
    if (path === "/api/v1/system/echo") return method === "POST";
    if (!path.startsWith("/api/v1/")) return false;
    const parts = path.slice(8).split("/");
    if (parts.some(p => !/^[a-zA-Z0-9_-]+$/.test(p) ||
        ["admin", "bootstrap", "lifecycle", "audit", "external-shares", "purge"].includes(p))) return false;
    const [root, area] = parts;
    if (readOnly.has(parts.join("/"))) return method === "GET";
    if (root === "organization" && area === "contacts") {
        return method === "PUT" && parts.length === 4 && parts[3] === "preference";
    }
    return roots.has(root) || (Object.hasOwn(sections, root) && sections[root].includes(area));
}

export function allowedChat(req) {
    return req.method === "GET" && /^\/ws\/chat\?ticket=[A-Za-z0-9_-]{43}$/.test(req.url) &&
        req.headers.upgrade?.toLowerCase() === "websocket" && req.headers["sec-websocket-version"] === "13" &&
        /^[A-Za-z0-9+/]{22}==$/.test(req.headers["sec-websocket-key"] ?? "") &&
        req.headers.origin === undefined && !req.headers["content-length"] && !req.headers["transfer-encoding"];
}

export function selectHeaders(headers, names) {
    return Object.fromEntries(names.filter(name => headers[name] !== undefined).map(name => [name, headers[name]]));
}

export const requestFields = ["authorization", "content-type", "content-length", "accept", "x-request-id",
    "x-haochat-device-id", "x-haochat-device-name", "x-haochat-device-platform"];
export const responseFields = ["content-type", "content-length", "content-disposition", "retry-after", "x-request-id"];
