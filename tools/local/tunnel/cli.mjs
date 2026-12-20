import { createInterface } from "node:readline/promises";
import { checkAgent, parseOptions, launch } from "./agent.mjs";
import { confirmBackend, openRelay } from "./relay.mjs";

async function main() {
    const options = parseOptions(process.argv.slice(2));
    if (!options) {
        console.error("用法  HaoChat-Tunnel.cmd [check|start] [8080|18080]");
        return 2;
    }
    const binary = process.env.HAOCHAT_NGROK_EXE || "F:/ragagent-main/ngrok/ngrok.exe";
    const agentReady = checkAgent(binary);
    const backendReady = await confirmBackend(options.port);
    console.log(agentReady ? "ngrok 本地配置检查通过。账号额度未验证。" : "ngrok 程序或配置检查失败。");
    console.log(backendReady ? "本地 HaoChat 已允许隔离测试。" :
        `端口 ${options.port} 未就绪或未允许隔离测试。请核对测试开关、初始化、验证码和限流。`);
    if (!agentReady || !backendReady) return 1;
    if (options.action === "check") return 0;
    if (!process.stdin.isTTY || !process.stdout.isTTY) return 2;
    const ui = createInterface({input: process.stdin, output: process.stdout});
    let relay, agent, address;
    function stop() { agent?.stop(); ui.close(); }
    try {
        const answer = await ui.question(`即将公开测试 API。仅限隔离测试数据。输入 OPEN ${options.port} 确认，其他输入取消。\n`);
        if (answer !== `OPEN ${options.port}`) return 2;
        if (!await confirmBackend(options.port)) return 1;
        relay = await openRelay(options.port);
        process.once("SIGINT", stop);
        process.once("SIGTERM", stop);
        ui.once("SIGINT", stop);
        ui.once("close", () => agent?.stop());
        agent = launch(binary, relay.port, url => {
            address = url;
            console.log(`测试入口 ${url}/  请核对后在 Android 测试版填写，勿公开传播。`);
        });
        console.log("当前窗口输入 status 查看状态，输入 stop 关闭本次隧道。");
        ui.on("line", async line => {
            if (line.trim() === "stop") stop();
            if (line.trim() === "status") {
                console.log(address ?? "等待 HTTPS 入口", await confirmBackend(options.port) ? "本地服务就绪" : "本地服务不可用");
            }
        });
        if (!await agent.done) {
            console.error("代理未就绪或已异常退出。请核对账号权限、域名与并发额度。");
            return 1;
        }
        return 0;
    } finally {
        stop();
        relay?.close();
    }
}

main().then(code => { process.exitCode = code; }).catch(() => {
    console.error("联调工具未能完成，未输出配置和请求详情。");
    process.exitCode = 1;
});
