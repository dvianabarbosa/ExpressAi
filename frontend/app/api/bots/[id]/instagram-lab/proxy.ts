import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendHeaders, backendIsConfigured, backendUrl } from "@/lib/backend";

// The proxy shape every Instagram Lab route needs — the same one app/api/bots/[id]/automations
// uses: session guard, backend-configured guard, backendFetch carrying the owner's email, and the
// error block that unwraps the backend's JSON {message|error} and falls back to raw text. Written
// once rather than nine times: the Lab's routes differ only in method, path suffix and body, and
// nine copies of the unwrapping block would drift the first time one of them is touched.
//
// Unlike the automations route, a missing backend is a 503 rather than an empty list: the backend
// is the Lab's only data source, so degrading to "no posts" would look like an empty Lab instead
// of a broken one. That matches app/api/bots/[id]/announcements.

/** The `?slide=` query the per-slide routes ride on. `proxyLab` builds the backend URL from a
 *  suffix and never sees the incoming request, so a query string only reaches the backend when a
 *  route puts it in that suffix — hence this, rather than nine routes each remembering to append
 *  `req.nextUrl.search`. Re-emitted rather than forwarded verbatim: the backend binds `slide` as
 *  an int and nothing else in the query is ours to pass on. */
export function slideQuery(req: NextRequest): string {
  const slide = req.nextUrl.searchParams.get("slide");
  return slide && /^\d+$/.test(slide) ? `?slide=${slide}` : "";
}

/** Proxies one call to `/api/bots/{botId}/instagram-lab{suffix}`. `suffix` must already carry any
 *  path segments encoded — see the callers, which encode postId. */
export async function proxyLab(
  botId: string,
  suffix: string,
  init?: RequestInit,
): Promise<NextResponse> {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Bot backend is not configured" }, { status: 503 });
  }

  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(botId)}/instagram-lab${suffix}`,
    init,
    session.user.email,
  );

  return unwrap(res);
}

/** Proxies a multipart upload to `/api/bots/{botId}/instagram-lab{suffix}`. A sibling of
 *  {@link proxyLab} rather than a flag on it because `backendFetch` force-sets
 *  `Content-Type: application/json`, which would destroy the multipart boundary — this one
 *  forwards the incoming request's own content type and raw body instead. */
export async function proxyLabUpload(
  botId: string,
  suffix: string,
  req: Request,
): Promise<NextResponse> {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Bot backend is not configured" }, { status: 503 });
  }

  const headers = backendHeaders(session.user.email);
  headers.set("Content-Type", req.headers.get("content-type") ?? "application/octet-stream");
  const res = await fetch(
    backendUrl(`/api/bots/${encodeURIComponent(botId)}/instagram-lab${suffix}`),
    { method: "POST", headers, body: await req.arrayBuffer() },
  );

  return unwrap(res);
}

async function unwrap(res: Response): Promise<NextResponse> {
  if (!res.ok) {
    const text = await res.text();
    let message = text || "Instagram Lab request failed";
    try {
      const parsed = JSON.parse(text);
      if (parsed && typeof parsed === "object") {
        message = parsed.message || parsed.error || message;
      }
    } catch {
      // not JSON; keep raw text
    }
    return NextResponse.json({ error: message }, { status: res.status });
  }

  // DELETE answers 204: there is no body to parse and res.json() would throw.
  if (res.status === 204) {
    return new NextResponse(null, { status: 204 });
  }
  return NextResponse.json(await res.json());
}
