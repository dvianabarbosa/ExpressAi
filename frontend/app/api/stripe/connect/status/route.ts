import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function GET() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { connected: false, stripeAccountId: null, livemode: false,
        connectedAt: null, deauthorizedAt: null },
    );
  }

  const res = await backendFetch(
    `/api/stripe/connect/status`,
    undefined,
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to load Stripe status" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
