export async function forward(request: Request, path: string) {
  const raw = request.headers.get("x-request-id") || "";
  const id = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(raw) ? raw : crypto.randomUUID();
  const headers = new Headers({"X-Request-Id": id});
  for (const h of ["content-type", "x-telegram-bot-api-secret-token"]) {
    const value = request.headers.get(h);
    if (value) headers.set(h, value);
  }
  let status = 502;
  try {
    let body: Blob | undefined;
    if (request.body) {
      const reader = request.body.getReader();
      const chunks: ArrayBuffer[] = [];
      let size = 0;
      for (;;) {
        const {value, done} = await reader.read();
        if (done) break;
        size += value.byteLength;
        if (size > 8100000) {
          await reader.cancel();
          status = 413;
          return new Response(null, {status, headers: {"X-Request-Id":id}});
        }
        chunks.push(new Uint8Array(value).buffer);
      }
      body = new Blob(chunks);
    }
    const res = await fetch((process.env.CORE_URL || "http://core:8080") + path,
      {method:request.method, headers, body, signal:request.signal, cache:"no-store"});
    status = res.status;
    return new Response(res.body, {status, headers: {"Content-Type":res.headers.get("content-type") || "application/json",
      "X-Request-Id":id, "Cache-Control":"no-store, no-transform","X-Accel-Buffering":"no"}});
  } catch {
    return Response.json({detail:"Core unavailable"}, {status, headers:{"X-Request-Id":id}});
  } finally {
    console.info(JSON.stringify({request_id:id, method:request.method, status}));
  }
}
