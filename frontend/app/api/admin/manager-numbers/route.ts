import { NextRequest, NextResponse } from "next/server";
import { adminEmail } from "@/lib/admin";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Operator-only proxy to the manager number list. The backend checks the operator again.
async function forward(init: RequestInit | undefined) {
  const email = await adminEmail();
  if (!email) {
    return NextResponse.json({ error: "Forbidden" }, { status: 403 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const res = await backendFetch("/api/admin/manager-numbers", init, email);
  if (res.status === 204) {
    return new NextResponse(null, { status: 204 });
  }
  const body = await res.json().catch(() => ({ error: "Request failed" }));
  return NextResponse.json(body, { status: res.status });
}

export async function GET() {
  return forward(undefined);
}

export async function POST(req: NextRequest) {
  const body = await req.json().catch(() => null);
  if (!body || typeof body !== "object") {
    return NextResponse.json({ error: "Invalid request" }, { status: 400 });
  }
  const { action, phoneId, wabaId, userId, capacity, pin } = body;
  return forward({
    method: "POST",
    body: JSON.stringify({ action, phoneId, wabaId, userId, capacity, pin }),
  });
}
