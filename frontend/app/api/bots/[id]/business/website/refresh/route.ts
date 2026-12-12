import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Re-reads the business website into the bot's knowledge brief. Backend-only: the fetch runs
// on the Java app's executor; the response is the bot with status PENDING and the page polls.
export async function POST(
  req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  const { id } = await params;
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Website knowledge requires the platform backend" }, { status: 501 });
  }
  const res = await backendFetch(
    `/api/bots/${id}/business/website/refresh`,
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    let message = "Failed to refresh the website knowledge";
    try {
      const data = await res.json();
      message = data?.message || data?.error || message;
    } catch {
      // non-JSON error body — keep the generic message
    }
    return NextResponse.json({ error: message }, { status: res.status });
  }
  return NextResponse.json(await res.json());
}
