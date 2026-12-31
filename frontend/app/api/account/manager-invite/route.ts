import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** The admin assistant's first message: GET its state, POST the owner's number (their opt-in). */
async function forward(init: RequestInit | undefined) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const res = await backendFetch("/api/account/manager-invite", init, session.user.email);
  const body = await res.json().catch(() => ({ error: "Request failed" }));
  return NextResponse.json(body, { status: res.status });
}

export async function GET() {
  return forward(undefined);
}

export async function POST(req: NextRequest) {
  const body = await req.json().catch(() => null);
  if (typeof body?.phone !== "string") {
    return NextResponse.json({ error: "Invalid request" }, { status: 400 });
  }
  return forward({ method: "POST", body: JSON.stringify({ phone: body.phone }) });
}
