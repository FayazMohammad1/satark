export const dynamic = "force-dynamic";
export function GET(request: Request) {
  const supplied = request.headers.get("X-Request-Id") || "";
  const id = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(supplied) ? supplied : crypto.randomUUID();
  console.info(JSON.stringify({request_id:id, path:"/health", status:200}));
  return Response.json({status:"ok"},{headers:{"X-Request-Id":id}});
}
