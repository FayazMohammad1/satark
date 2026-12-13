import {expect,test} from "@playwright/test";
test.beforeEach(async({page})=>{
  const login=await page.request.post("/api/session/login",{data:{username:"citizen",password:process.env.PASSWORD_CITIZEN||"citizen-demo"}});
  expect(login.ok()).toBeTruthy();
});
for(const name of ["Digital arrest","KYC update","Part-time task"]) {
  test(name,async({page})=>{
    await page.goto("/");
    await page.getByRole("radio",{name}).check();
    await page.getByRole("button",{name:"Analyse conversation"}).click();
    await expect(page.locator("ol li")).toHaveCount(5);
    await expect(page.locator(".points")).toHaveText(["0 / 100","12 / 100","28 / 100","53 / 100","90 / 100"]);
    await expect(page.getByRole("status").filter({hasText:"after urging secrecy"})).toBeVisible();
    await page.getByLabel("Explanation language").selectOption("ta");
    await expect(page.locator("li [lang=ta]").last()).toContainText("பணம்");
    await expect(page.locator(".warning[lang=ta]")).toContainText("பணம்");
    await page.reload();
    await expect(page.locator("li .points").last()).toHaveText("90 / 100");
    await expect(page.locator(".warning")).toContainText("after urging secrecy");
  });
}

test("a fresh and a reconnected feed expose committed frames",async({page})=>{
  await page.goto("/");
  const result=await page.evaluate(async()=>{
    const imported=await fetch("/api/conversations/import",{method:"POST",headers:{"Content-Type":"application/json"},
      body:JSON.stringify({kind:"text",content:"Hello there\nThis is the KYC desk.\nKeep this review private.\nTransfer the fee."})});
    if(!imported.ok) throw Error("Import failed");
    const {id}=await imported.json();
    const path="/api/conversations/"+id;
    const read=async(start:boolean)=>new Promise<number[]>((resolve,reject)=>{
      const source=new EventSource(path+"/stream"), values:number[]=[];
      source.onerror=()=>{source.close();reject(Error("SSE disconnected"));};
      source.onmessage=async event=>{
        const state=JSON.parse(event.data);
        values.push(state.score);
        if(start && state.status==="imported") {
          const response=await fetch(path+"/analyze",{method:"POST"});
          if(!response.ok){source.close();reject(Error("Analysis failed"));}
        }
        if(state.status==="complete"){source.close();resolve(values);}
      };
    });
    return [await read(true),await read(false)];
  });
  expect(result[0]).toEqual([0,0,12,37,74]);
  expect(result[1]).toEqual([74]);
});

test("a reviewed screenshot goes through local OCR",async({page,request})=>{
  const image=await request.get("/samples/kyc.png");
  expect(image.ok()).toBeTruthy();
  await page.goto("/");
  await page.getByRole("button",{name:"Upload",exact:true}).click();
  await page.locator("input[type=file]").setInputFiles({name:"kyc.png",mimeType:"image/png",buffer:await image.body()});
  await page.getByRole("button",{name:"Analyse conversation"}).click();
  await expect(page.locator("ol li").last()).toContainText("Payment request",{timeout:30000});
});
