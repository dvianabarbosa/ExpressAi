import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function POST() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }

  const res = await backendFetch(
    `/api/account/billing/portal`,
    { method: "POST" },
    session.user.email,
  );
  const text = await res.text();
  if (!res.ok) {
    return NextResponse.json({ error: text || "Could not open billing portal" }, {
      status: res.status,
    });
  }
  return NextResponse.json(text ? JSON.parse(text) : {});
}
