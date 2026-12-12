import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/**
 * Proxy-only route-handler body for backend features with no Prisma dev-fallback (webhook
 * endpoints, API keys — secrets/hashing/outbox only exist backend-side). Returns 501 when the
 * backend proxy is not configured, mirroring conversations/[id]/pause.
 */
export async function proxyBackendRoute(
  path: string,
  init?: { method?: string; body?: unknown },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "This feature requires the backend proxy" },
      { status: 501 },
    );
  }
  const res = await backendFetch(
    path,
    {
      method: init?.method ?? "GET",
      body: init?.body === undefined ? undefined : JSON.stringify(init.body),
    },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Request failed" },
      { status: res.status },
    );
  }
  if (res.status === 204 || res.status === 202) {
    return new NextResponse(null, { status: res.status });
  }
  return NextResponse.json(await res.json(), { status: res.status });
}
