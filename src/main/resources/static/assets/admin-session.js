// A page is bound to one login. Losing it ends the page lifetime, including pending responses.
function adminRequests({state, session, send, invalidate}) {
    const lifetime = new AbortController();
    function stop() {
        if (lifetime.signal.aborted) return;
        state.token = null;
        lifetime.abort();
        invalidate();
    }
    function current() {
        return !lifetime.signal.aborted && Boolean(state.token) && session()?.accessToken === state.token;
    }
    function requireLogin() {
        if (current()) return;
        stop();
        throw new Error("登录状态已变化，请重新进入管理页面");
    }
    async function api(path, options = {}) {
        requireLogin();
        const headers = {...options.headers, "Content-Type": "application/json", Authorization: "Bearer " + state.token};
        const response = await send(path, {...options, headers, signal: lifetime.signal, cache: "no-store"});
        if (response.status === 401) stop();
        requireLogin();
        if (response.status === 204) return null;
        const result = await response.json().catch(() => {
            if (response.ok) throw new Error("无法读取服务端响应，请核实操作结果");
            return null;
        });
        requireLogin();
        if (!response.ok) throw new Error(result?.message || "请求失败（" + response.status + "）");
        return result;
    }
    return {api, current, stop};
}

function bindAdminPage(state, session) {
    const guard = adminRequests({state, session, send: (url, options) => fetch(url, options), invalidate() {
        for (const dialog of document.querySelectorAll("dialog[open]")) dialog.close();
        for (const id of ["secret", "invitationResult", "identity", "botResult"]) {
            document.getElementById(id)?.replaceChildren();
        }
        document.getElementById("integrationPanel")?.dispatchEvent(new Event("haochat-invalidate"));
        const main = document.querySelector("main");
        main.inert = true;
        main.classList.add("hidden");
        const notice = document.createElement("p");
        notice.className = "notice";
        notice.id = "adminSessionEnded";
        notice.setAttribute("role", "alert");
        notice.textContent = "登录状态已变化，请返回聊天页核对账号后重新进入。未确认的操作请先核实结果。";
        main.before(notice);
    }});
    function verify() {
        if (state.token && !guard.current()) guard.stop();
    }
    window.addEventListener("focus", verify);
    window.addEventListener("storage", verify);
    document.addEventListener("visibilitychange", verify);
    window.addEventListener("pagehide", guard.stop);
    window.addEventListener("pageshow", event => {
        if (event.persisted) location.reload();
        else verify();
    });
    return guard.api;
}
