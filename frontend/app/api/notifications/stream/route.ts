import { getDataMode } from "@/demo/mode";
import { getAccessToken } from "@/features/session/session";

const streamHeaders = {
  "Content-Type": "text/event-stream; charset=utf-8",
  "Cache-Control": "no-cache, no-transform",
  "X-Accel-Buffering": "no",
};

export async function GET(request: Request) {
  const base = process.env.BACKEND_URL;
  if ((await getDataMode()) !== "api" || !base) return new Response(null, { status: 204 });
  const token = await getAccessToken();
  if (!token) return new Response(null, { status: 204 });

  try {
    const upstream = await fetch(new URL("/api/v1/notifications/stream", base), {
      headers: { Accept: "text/event-stream", Authorization: "Bearer " + token },
      cache: "no-store",
      redirect: "error",
      signal: request.signal,
    });
    if (upstream.ok && upstream.body && upstream.headers.get("content-type")?.startsWith("text/event-stream")) {
      return new Response(upstream.body, { headers: streamHeaders });
    }
    await upstream.body?.cancel();
    if ([401, 403, 404].includes(upstream.status)) return new Response(null, { status: 204 });
  } catch {
    if (request.signal.aborted) return new Response(null, { status: 204 });
  }

  // EventSource reconnects after a temporary upstream failure once this stream ends.
  return new Response("retry: 5000\n\n", { headers: streamHeaders });
}
