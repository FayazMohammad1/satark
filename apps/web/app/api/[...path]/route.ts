import {forward} from "../../proxy";

async function handle(req: Request, ctx: {params: Promise<{path: string[]}>}) {
  const path = (await ctx.params).path.join("/");
  if (!/^(health|conversations\/(import|[0-9a-f-]{36}\/(analyze|stream)))$/.test(path))
    return new Response(null,{status:404});
  return forward(req,"/api/"+path);
}
export {handle as GET, handle as POST};
