import "server-only";

/** 바이너리와 Range 응답을 변환하지 않고 전달한다. 토큰은 서버 안에서만 쓴다. */
export async function proxyFile(request: Request, path: string, token: string, privateCache = false) {
  const base = process.env.BACKEND_URL;
  if (!base) return Response.json({ error: { detail: "아직 연동되지 않은 API예요." } }, { status: 503 });
  const headers = new Headers({ Authorization: `Bearer ${token}` });
  for (const name of ["content-type", "range", "if-range"]) {
    const value = request.headers.get(name);
    if (value) headers.set(name, value);
  }
  try {
    const upstream = await fetch(new URL(path, base), {
      method: request.method, headers, cache: "no-store", redirect: "error", signal: request.signal,
      ...(request.method === "POST" || request.method === "PUT" ? { body: request.body, duplex: "half" } : {}),
    } as RequestInit);
    const responseHeaders = new Headers({ "Cache-Control": "private, no-store", "X-Content-Type-Options": "nosniff" });
    for (const name of ["content-type", "content-length", "content-range", "accept-ranges", "content-disposition"]) {
      const value = upstream.headers.get(name);
      if (value) responseHeaders.set(name, value);
    }
    if (privateCache && upstream.ok) {
      const policy = upstream.headers.get("Cache-Control");
      if (policy?.includes("private") && !policy.includes("public")) responseHeaders.set("Cache-Control", policy);
    }
    return new Response(request.method === "HEAD" ? null : upstream.body, { status: upstream.status, headers: responseHeaders });
  } catch {
    return Response.json({ error: { detail: "파일 서버에 연결하지 못했어요. 다시 시도해 주세요." } }, { status: 503 });
  }
}
