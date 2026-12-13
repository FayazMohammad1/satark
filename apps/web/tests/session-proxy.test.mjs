import assert from "node:assert/strict";
import {test} from "node:test";
import {forward} from "../app/proxy.ts";

test("sign-in returns the core cookie with its browser attributes",async t=>{
  const cookie="satark_session=example; Path=/; HttpOnly; SameSite=Strict";
  t.mock.method(globalThis,"fetch",async()=>Response.json({username:"citizen"},{headers:{"set-cookie":cookie}}));
  const response=await forward(new Request("http://localhost/api/session/login",{method:"POST"}),"/api/session/login");
  assert.equal(response.headers.get("set-cookie"),cookie);
  assert.match(response.headers.get("cache-control"),/no-store/);
});

test("analysis and SSE forward only the Satark session",async t=>{
  const sent=[];
  t.mock.method(globalThis,"fetch",async(url,opts)=>{
    sent.push(opts.headers.get("cookie"));
    return new Response("data: {}\n\n",{headers:{"content-type":"text/event-stream"}});
  });
  const request=new Request("http://localhost/api/conversations/test/stream",{headers:{cookie:"other=private; satark_session=example; tracking=abc"}});
  const response=await forward(request,"/api/conversations/test/stream");
  assert.deepEqual(sent,["satark_session=example"]);
  assert.equal(response.headers.get("content-type"),"text/event-stream");
  assert.equal(await response.text(),"data: {}\n\n");
});

test("Telegram webhook never forwards a browser session",async t=>{
  t.mock.method(globalThis,"fetch",async(url,opts)=>{
    assert.equal(opts.headers.get("cookie"),null);
    assert.equal(opts.headers.get("x-telegram-bot-api-secret-token"),"example");
    return Response.json({status:"ok"});
  });
  const req=new Request("http://localhost/webhooks/telegram",{method:"POST",
    headers:{cookie:"satark_session=example","x-telegram-bot-api-secret-token":"example"}});
  assert.equal((await forward(req,"/webhooks/telegram")).status,200);
});
