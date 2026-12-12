import { NextResponse } from "next/server";
import { adminEmail } from "@/lib/admin";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Operator-only proxy to the backend spend report (spec 2026-09-25-account-spend-monitor).
export async function GET() {
  const email = await adminEmail();
  if (!email) {
    return NextResponse.json({ error: "Forbidden" }, { status: 403 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const res = await backendFetch("/api/admin/spend", undefined, email);
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to load spend" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
