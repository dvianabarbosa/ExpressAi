import { NextRequest, NextResponse } from "next/server";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** Public: a visitor of the landing page starts on WhatsApp with only a phone. */
async function forward(init?: RequestInit) {
  const res = await backendFetch("/api/internal/start", init);
  const body = await res.json().catch(() => ({ error: "Request failed" }));
  return NextResponse.json(body, { status: res.status });
}

export async function GET() {
  if (!backendIsConfigured()) return NextResponse.json({ available: false });
  return forward().catch(() => NextResponse.json({ available: false }));
}

export async function POST(req: NextRequest) {
  const body = await req.json().catch(() => null);
  if (typeof body?.phone !== "string" || body.phone.length > 30) {
    return NextResponse.json({ error: "Invalid request" }, { status: 400 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const visitor = (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim().slice(0, 64);
  return forward({ method: "POST", body: JSON.stringify({ phone: body.phone, visitor }) });
}
