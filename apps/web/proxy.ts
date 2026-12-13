import {NextResponse, type NextRequest} from "next/server";

export function proxy(request: NextRequest) {
  const supplied=request.headers.get("X-Request-Id") || "";
  const id=/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(supplied)?supplied:crypto.randomUUID();
  const response=NextResponse.next();
  response.headers.set("X-Request-Id",id);
  console.info(JSON.stringify({request_id:id,method:request.method,path:"/"}));
  return response;
}
export const config = {matcher:"/"};
