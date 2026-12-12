import { NextRequest } from "next/server";
import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

type Params = { params: Promise<{ id: string }> };

// Not proxyBackendRoute: the 202 body is the stored message, which the panel appends at once.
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
  if (!body || typeof body.text !== "string") {
    return NextResponse.json({ error: "text is required" }, { status: 400 });
  }
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/owner-thread/messages`,
    { method: "POST", body: JSON.stringify({ text: body.text }) },
    session.user.email,
  );
  return NextResponse.json(await res.json().catch(() => ({})), { status: res.status });
}
