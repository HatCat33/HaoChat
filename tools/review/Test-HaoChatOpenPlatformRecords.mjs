import {test} from "node:test";
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import {runInNewContext, Script} from "node:vm";

const read = name => readFileSync(new URL("../../src/main/resources/static/" + name, import.meta.url), "utf8");
const source = read("assets/open-platform-records.js");
const html = read("admin/open-platform.html");
const failed = {id:"d1", applicationId:"app1", eventType:"bot.created", status:"DEAD_LETTER",
    attempts:[{attemptNo:1, failureCode:"TIMEOUT", durationMs:42}], attemptCount:1};
function node() {
    return {value:"",textContent:"",children:[],append(child){this.children.push(child);},
        replaceChildren(){this.children=[];},focus(){this.focused=true;}};
}
function setup(api, confirm = () => true) {
    const elements = {};
    const $ = id => elements[id] ??= node();
    const context = {document:{createElement:node}};
    runInNewContext(source, context);
    let valid = true;
    const records = context.createPlatformRecords({$,api,confirm,current:()=>valid,
        row:(title, detail, buttons=[])=>({title,detail,buttons,firstElementChild:node()}),
        action:(text, click)=>({text,click})});
    return {$,records,exit:()=>{valid=false;records.clear();}};
}

test("page wiring and explicit filters",()=>{
    new Script(html.split("<script>")[1].split("</script>")[0]);
    for (const key of ["deliveryStatus","deliveryQuery","auditQuery","deliveryNote","replayNote","auditNote",
        "resetDelivery","resetAudit"]) assert.ok(html.includes('id="'+key+'"'));
    assert.ok(html.includes("/assets/open-platform-records.js"));
    assert.ok(!source.includes("innerHTML"));
});

test("latest delivery status owns results, old response cannot restore stale rows",async()=>{
    let resolve;
    const {records,$} = setup(path=>path.endsWith("status=DEAD_LETTER") ? [failed] :
        new Promise(done=>{resolve=done;}));
    const old = records.deliveries.load();
    $("deliveryStatus").value="DEAD_LETTER";
    await $("deliveryStatus").onchange();
    resolve([]);
    await old;
    assert.equal($("deliveries").children.length,1);
    assert.match(JSON.stringify($("deliveries").children),/TIMEOUT/);
    $("deliveryQuery").value="other";
    $("deliveryQuery").oninput();
    assert.equal($("deliveries").children.length,0);
});

test("audit filters only declared fields, related audit action focuses the query",async()=>{
    const {records,$} = setup(path=>path.includes("audit") ?
        [{applicationId:"app1",eventType:"created",sourceIp:"private",metadata:"private",requestId:"trace"}] : [failed]);
    await Promise.all([records.audit.load(),records.deliveries.load()]);
    assert.doesNotMatch(JSON.stringify($("audit").children),/private/);
    $("auditQuery").value="private";
    $("auditQuery").oninput();
    assert.equal($("audit").children.length,0);
    $("deliveries").children[0].buttons[0].click();
    assert.equal($("audit").children.length,1);
    assert.equal($("auditQuery").focused,true);
});

test("cancel and stale row cannot submit",async()=>{
    let posts=0;
    const {records,$}=setup((_,opts)=>{if(opts)posts++;return [failed];},message=>{
        assert.match(message,/app1/);assert.match(message,/d1/);return false;
    });
    await records.deliveries.load();
    const click=$("deliveries").children[0].buttons[1].click;
    await click();
    records.clear();
    await click();
    assert.equal(posts,0);
});

test("prevents duplicate replay and distinguishes accepted operation from reload failure",async()=>{
    let finish, posts=0;
    const {records,$}=setup((path,options)=>{
        if(options){posts++;return new Promise(done=>{finish=done;});}
        if(posts)throw new Error();
        return [failed];
    });
    await records.deliveries.load();
    const click=$("deliveries").children[0].buttons[1].click;
    const pending=click();
    await click();
    finish({id:"new-id"});
    await pending;
    assert.equal(posts,1);
    assert.match($("replayNote").textContent,/已受理.*new-id.*刷新/);
    assert.equal($("deliveries").children.length,0);
});

test("unknown write does not offer immediate retry, logout drops in-flight audit",async()=>{
    let finish;
    const {records,$,exit}=setup((path,options)=>{
        if(options)throw new Error();
        if(path.includes("audit"))return new Promise(done=>{finish=done;});
        return [failed];
    });
    await records.deliveries.load();
    await $("deliveries").children[0].buttons[1].click();
    assert.match($("replayNote").textContent,/未确认/);
    assert.equal($("deliveries").children[0].buttons[1].disabled,true);
    const pending=records.audit.load();
    exit();
    finish([{eventType:"old"}]);
    await pending;
    assert.equal($("audit").children.length,0);
    assert.equal($("deliveries").children.length,0);
});
