import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

type Params = { params: Promise<{ id: string }> };

/**
 * The dashboard test chat (spec assistant-test-chat). Unlike `proxyBackendRoute`, the backend's
 * JSON body passes through on every status: the panel needs `retryAfterSeconds` from a 429 and
 * `error: "spend_cap_reached"` from a 402, not a stringified error.
 */
export async function POST(req: NextRequest, { params }: Params) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "This feature requires the backend proxy" }, { status: 501 });
  }
  const { id } = await params;
  const body = await req.json().catch(() => null);
  if (!body || typeof body.message !== "string") {
    return NextResponse.json({ error: "message is required" }, { status: 400 });
  }
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/test-chat`,
    {
      method: "POST",
      body: JSON.stringify({
        history: Array.isArray(body.history) ? body.history : [],
        message: body.message,
        proposalId: typeof body.proposalId === "string" ? body.proposalId : undefined,
      }),
    },
    session.user.email,
  );
  const text = await res.text();
  let payload: unknown;
  try {
    payload = text ? JSON.parse(text) : {};
  } catch {
    payload = { error: text || "Request failed" };
  }
  return NextResponse.json(payload, { status: res.status });
}
