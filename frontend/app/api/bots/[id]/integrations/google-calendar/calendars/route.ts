import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// The calendars the bot's connected Google account can write to (calendar picker). Proxied
// because the Lightsail router only forwards webhooks, /api/v1 and /api/internal/voice to Spring.
export async function GET(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  const { id } = await params;
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "The calendar picker requires the platform backend" }, { status: 501 });
  }
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/integrations/google-calendar/calendars`,
    { method: "GET" },
    session.user.email,
  );
  if (!res.ok) {
    let message = "Failed to load the calendars";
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
