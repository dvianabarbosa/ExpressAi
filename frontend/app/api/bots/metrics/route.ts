import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Trailing-7-day activity per bot, aggregated by the Java backend. Without the backend proxy
// (local Prisma dev) there is no aggregation source, so return an empty list and let the
// dashboard render placeholders.
export async function GET() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return NextResponse.json([]);
  }

  const res = await backendFetch("/api/bots/metrics", undefined, session.user.email);
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to load metrics" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
