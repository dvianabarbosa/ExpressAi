import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function POST(req: Request) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }

  const body = await req.json().catch(() => ({}));
  const plan = typeof body?.plan === "string" ? body.plan : "";
  if (!plan) {
    return NextResponse.json({ error: "plan is required" }, { status: 400 });
  }

  const res = await backendFetch(
    `/api/account/billing/checkout?plan=${encodeURIComponent(plan)}`,
    { method: "POST" },
    session.user.email,
  );
  const text = await res.text();
  if (!res.ok) {
    return NextResponse.json({ error: text || "Checkout failed" }, { status: res.status });
  }
  return NextResponse.json(text ? JSON.parse(text) : {});
}
