import {expect,test} from "@playwright/test";

test("family sessions sort by last activity and show reviewed dialogue",async({page})=>{
  const older="2026-12-15T04:10:00Z", newer="2026-12-15T06:18:00Z";
  const alerts=[
    {id:"one",citizen:"citizen",created:"2026-12-15T05:00:00Z",summary:"Older alert",acknowledged:true,events:[{time:older,kind:"notification_call",note:"WhatsApp call notification appeared."}]},
    {id:"two",citizen:"citizen",created:older,summary:"Unsaved sender. AI assessment: impersonation. Score 85/100.",
      acknowledged:false,events:[
        {time:older,kind:"notification_event",note:"The sender claimed to represent the cyber cell."},
        {time:older,kind:"notification_call",note:"WhatsApp call notification appeared."},
        {time:older,kind:"app_foreground",note:"PhonePe opened."},
        {time:newer,kind:"call_state",note:"Reviewed call",transcript:"Caller: Pay now.\nReceiver: Why?"}
      ]}
  ];
  await page.route("**/api/session",route=>route.fulfill({json:{username:"family",role:"family"}}));
  await page.route("**/api/contacts",route=>route.fulfill({json:[{id:"contact",citizen:"citizen",state:"active"}]}));
  await page.route("**/api/alerts/family",route=>route.fulfill({json:alerts}));
  await page.goto("/family");
  const sessions=page.locator(".session-card");
  await expect(sessions).toHaveCount(2);
  await expect(sessions.first()).toContainText("posing as a cyber cell officer");
  await expect(sessions.first().locator(".activity .bubble").first()).toContainText("Reviewed call");
  const activity=sessions.first().locator(".activity");
  const left=(kind:string)=>activity.locator(".bubble."+kind).first().evaluate(el=>el.getBoundingClientRect().left);
  await expect(activity.locator(".payment")).toContainText("PhonePe opened.");
  expect(await left("payment")).toBe(await left("call"));
  expect(await left("payment")).toBe(await left("message"));
  await expect(sessions.first()).toContainText("Message score 85/100");
  await expect(sessions.first()).not.toContainText("No call summary");
  await sessions.last().locator("summary").click();
  await expect(sessions.last().getByRole("status")).toContainText("No call summary");
  await page.getByText("Read reviewed transcript").click();
  await expect(page.getByText("Pay now.",{exact:false})).toBeVisible();
  await expect(page.getByText("Why?",{exact:false})).toBeVisible();
});

test("an automatic review shows the call score, summary and English speaker turns",async({page})=>{
  const time="2026-12-15T07:18:00Z";
  const alert={id:"auto",citizen:"citizen",created:time,summary:"Call review · coercion · Score 95/100",
    acknowledged:false,events:[
      {time,kind:"notification_call",note:"WhatsApp call notification appeared."},
      {time,kind:"call_state",note:"AI call summary: A caller demanded payment.",transcript:"Speaker 0: Transfer money.\nSpeaker 1: Why?"}
    ]};
  await page.route("**/api/session",route=>route.fulfill({json:{username:"family",role:"family"}}));
  await page.route("**/api/contacts",route=>route.fulfill({json:[{id:"contact",citizen:"citizen",state:"active"}]}));
  await page.route("**/api/alerts/family",route=>route.fulfill({json:[alert]}));
  await page.goto("/family");
  await expect(page.locator(".session-card")).toContainText("Call score 95/100");
  await expect(page.getByText("AI call summary:",{exact:false})).toBeVisible();
  await expect(page.getByText("No call summary",{exact:false})).toHaveCount(0);
  await page.getByText("Read automatic transcript").click();
  await expect(page.getByText("Speaker 0",{exact:true})).toBeVisible();
  await expect(page.getByText("Speaker 1",{exact:true})).toBeVisible();
});

test("context alerts explain observed pressure and distinguish call status from speech",async({page})=>{
  const time="2026-12-16T09:00:00Z";
  const alert={id:"context",citizen:"citizen",created:time,summary:"Context assessment · coercion · Score 93/100. The sender demanded a secret transfer.",
    acknowledged:false,events:[{time,kind:"call_state",note:"Cellular line still active after 1 min 0 sec."}]};
  await page.route("**/api/session",route=>route.fulfill({json:{username:"family",role:"family"}}));
  await page.route("**/api/contacts",route=>route.fulfill({json:[{id:"contact",citizen:"citizen",state:"active"}]}));
  await page.route("**/api/alerts/family",route=>route.fulfill({json:[alert]}));
  await page.goto("/family");
  await expect(page.locator(".warning")).toContainText("The sender demanded a secret transfer.");
  await expect(page.locator(".warning")).toContainText("93/100");
  await expect(page.locator(".activity")).toContainText("Cellular line still active");
  await expect(page.locator(".dialogue")).toHaveCount(0);
});

test("a callback request is visible before expanding an alert",async({page})=>{
  const time="2026-12-17T09:00:00Z";
  const alert={id:"callback",citizen:"citizen",created:time,summary:"Earlier alert",acknowledged:false,
    events:[{time,kind:"help",note:"The citizen requested a call. Please contact them now."}]};
  await page.route("**/api/session",route=>route.fulfill({json:{username:"family",role:"family"}}));
  await page.route("**/api/contacts",route=>route.fulfill({json:[{id:"contact",citizen:"citizen",state:"active"}]}));
  await page.route("**/api/alerts/family",route=>route.fulfill({json:[alert]}));
  await page.goto("/family");
  await expect(page.locator(".warning")).toContainText("requested a call");
  await expect(page.locator(".activity")).toContainText("Call requested");
  await expect(page.locator(".warning")).toContainText("Earlier alert");
});

test("screen observations share one alert summary and keep other activity",async({page})=>{
  const start="2026-12-17T02:07:36Z",end="2026-12-17T02:07:48Z";
  const summary="A person claiming to be an officer threatened arrest and demanded payment.";
  const screen=["Apparent incoming message.","apparent citizen reply.","Apparent incoming message.",
    "Estimated sender activity · requested payment."].map((note,index)=>({
      time:index<2?start:end,kind:"notification_event",note:"WhatsApp screen · "+note
    }));
  const alert={id:"screen",citizen:"citizen",created:end,summary:"Context assessment · impersonation · Score 90/100. "+summary,
    acknowledged:false,events:[
      {time:start,kind:"screen_share",note:"WhatsApp screen · Review requested."}
    ]};
  const mixed={...alert,id:"mixed",events:[...screen,
    {time:end,kind:"notification_event",note:"Message received from an unsaved number."},
    {time:end,kind:"app_foreground",note:"PhonePe opened."}]};
  await page.route("**/api/session",route=>route.fulfill({json:{username:"family",role:"family"}}));
  await page.route("**/api/contacts",route=>route.fulfill({json:[{id:"contact",citizen:"citizen",state:"active"}]}));
  await page.route("**/api/alerts/family",route=>route.fulfill({json:[mixed,alert]}));
  await page.goto("/family");
  const cards=page.locator(".session-card");
  await expect(cards).toHaveCount(2);
  await expect(page.getByText(/WhatsApp screen ·/)).toHaveCount(0);
  for(const card of [cards.first(),cards.last()]) {
    await expect(card.getByText("WhatsApp chat summary")).toBeVisible();
    await expect(card.getByText(summary,{exact:false})).toHaveCount(1);
    await expect(card.locator(".warning")).toContainText("90/100");
    await expect(card.getByRole("button",{name:"Acknowledge"})).toBeVisible();
    await expect(card.locator(".session-heading time")).toHaveAttribute("datetime",start);
  }
  await expect(cards.first().locator(".activity summary")).toContainText("2 updates");
  await expect(cards.first().locator(".activity")).toContainText("PhonePe opened.");
  await expect(cards.first().locator(".activity")).toContainText("Message received from an unsaved number.");
  await expect(cards.last().locator(".activity")).toHaveCount(0);
});

for (const role of ["family","citizen"]) {
  test(role+" dashboard follows system theme and fits small phones",async({page})=>{
    await page.route("**/api/session",route=>route.fulfill({json:{username:role,role}}));
    await page.route("**/api/contacts",route=>route.fulfill({json:[{id:"contact",citizen:"citizen",state:"active"}]}));
    await page.route("**/api/alerts/family",route=>route.fulfill({json:[]}));
    await page.setViewportSize({width:360,height:800});
    await page.goto(role==="family"?"/family":"/");
    await expect(page.locator(".banner h1")).toHaveText(role==="family"?"Family dashboard":"Conversation review");
    for (const colorScheme of ["light","dark"] as const) {
      await page.emulateMedia({colorScheme});
      await expect(page.locator("html")).toHaveCSS("color-scheme",colorScheme);
      expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
      await expect(page.locator("body")).toHaveCSS("background-color",colorScheme==="dark"?"rgb(10, 23, 31)":"rgb(234, 242, 243)");
    }
  });
}

test("the browser icon matches the Satark shield before sign-in", async ({page})=>{
  await page.route("**/api/session",route=>route.fulfill({status:401,json:{}}));
  await page.goto("/");
  const shield=page.locator(".wordmark .mark path");
  await expect(shield).toHaveCount(1);
  const icon=page.locator('link[rel="icon"][type="image/svg+xml"]');
  await expect(icon).toHaveCount(1);
  const file=await page.request.get(new URL((await icon.getAttribute("href"))!,page.url()).href);
  expect(file.ok()).toBeTruthy();
  expect(await file.text()).toContain(await shield.getAttribute("d"));
  await expect(page.locator('link[rel="apple-touch-icon"]')).toHaveCount(1);
});

test("a requested app opening explains both steps without implying a payment",async({page})=>{
  const time="2026-12-17T07:18:00Z";
  const note="On WhatsApp, the sender asked to open Telegram. The user then opened Telegram.";
  const alert={id:"linked",citizen:"citizen",created:time,summary:note+" Score 60/100.",
    acknowledged:false,events:[{time,kind:"app_foreground",note}]};
  await page.route("**/api/session",route=>route.fulfill({json:{username:"family",role:"family"}}));
  await page.route("**/api/contacts",route=>route.fulfill({json:[{id:"contact",citizen:"citizen",state:"active"}]}));
  await page.route("**/api/alerts/family",route=>route.fulfill({json:[alert]}));
  await page.goto("/family");
  await expect(page.locator(".session-card .warning")).toContainText(note);
  await expect(page.locator(".session-card")).not.toContainText("payment app");
});
