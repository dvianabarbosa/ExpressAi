import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function POST() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Bot backend is not configured" },
      { status: 503 },
    );
  }

  const res = await backendFetch(
    `/api/stripe/connect/disconnect`,
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to disconnect Stripe" },
      { status: res.status },
    );
  }
  return new NextResponse(null, { status: 204 });
}
