import {forward} from "../../proxy";

async function handle(req: Request, ctx: {params: Promise<{path: string[]}>}) {
  const path = (await ctx.params).path.join("/");
  if (req.method === "POST" && req.headers.has("origin") &&
      (!URL.canParse(req.headers.get("origin")!) || new URL(req.headers.get("origin")!).host !== req.headers.get("host")))
    return new Response(null,{status:403});
  if (!/^(health|session(?:\/(?:login|logout))?|contacts(?:\/[0-9a-f-]{36}\/(?:accept|revoke))?|alerts\/(?:family|[0-9a-f-]{36}\/ack)|risk\/check-payment|mobile\/devices\/pair|mobile\/devices\/[0-9a-f-]{36}\/(?:revoke|calls)|mobile\/(?:signals|feedback|assess|transcribe|review-call|recording-review|call-clip)|conversations\/(import|[0-9a-f-]{36}\/(analyze|stream)))$/.test(path))
    return new Response(null,{status:404});
  return forward(req,"/api/"+path);
}
export {handle as GET, handle as POST};
