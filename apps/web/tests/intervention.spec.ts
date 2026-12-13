import {expect,test} from "@playwright/test";

test("consented family receives one alert, acknowledges it, and can withdraw",async({browser,baseURL})=>{
  const citizen=await browser.newContext({baseURL}), family=await browser.newContext({baseURL});
  try {
    for(const [ctx,username] of [[citizen,"citizen2"],[family,"family2"]] as const) {
      const response=await ctx.request.post("/api/session/login",{data:{username,password:process.env["PASSWORD_"+username.toUpperCase()]||username+"-demo"}});
      expect(response.ok()).toBeTruthy();
    }
    const c=await citizen.newPage(), f=await family.newPage();
    await c.goto("/family");
    await c.getByLabel("Family account").selectOption("family2");
    await c.getByRole("button",{name:"Invite contact"}).click();
    await f.goto("/family");
    await f.getByRole("button",{name:"Accept invitation"}).click();
    await expect(f.getByRole("button",{name:"Revoke consent"})).toBeVisible();
    await c.goto("/");
    await c.getByRole("button",{name:"Analyse conversation"}).click();
    await c.getByRole("link",{name:"Check a mock UPI payment"}).click();
    const id=new URL(c.url()).searchParams.get("conversation");
    expect((await family.request.post("/api/conversations/"+id+"/analyze")).status()).toBe(403);
    await c.getByRole("button",{name:"Check payment",exact:true}).click();
    await expect(c.getByRole("heading",{name:"Pause before paying"})).toBeVisible();
    await c.getByRole("button",{name:"Start ten-minute pause"}).click();
    await expect(c.getByText("Check again after")).toBeVisible();
    await c.reload();
    await c.getByRole("button",{name:"Check payment",exact:true}).click();
    await expect(c.getByText("Check again after")).toBeVisible();
    await c.getByRole("button",{name:"Notify Trusted Circle"}).click();
    await expect(c.getByText("Alert available to your consented contacts.")).toBeVisible();
    await f.getByRole("button",{name:"Refresh alerts"}).click();
    await expect(f.getByText(/Score 90\/100/)).toHaveCount(1);
    await f.getByRole("button",{name:"Acknowledge",exact:true}).click();
    await expect(f.getByText("Acknowledged",{exact:true})).toBeVisible();
    await f.getByRole("button",{name:"Revoke consent"}).click();
    await expect(f.getByText("No alerts for your active contacts.")).toBeVisible();
  } finally {await citizen.close();await family.close();}
});
