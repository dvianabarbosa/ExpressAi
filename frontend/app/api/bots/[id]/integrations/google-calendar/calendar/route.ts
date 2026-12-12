import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Points the bot at one calendar of its connected Google account. The backend re-validates the
// id against the account's writable list; this route only forwards.
export async function PUT(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  const { id } = await params;
  const body = await req.json().catch(() => null);
  const calendarId = typeof body?.calendarId === "string" ? body.calendarId.trim() : "";
  if (!calendarId) {
    return NextResponse.json({ error: "calendarId is required" }, { status: 400 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "The calendar picker requires the platform backend" }, { status: 501 });
  }
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/integrations/google-calendar/calendar`,
    { method: "PUT", body: JSON.stringify({ calendarId }) },
    session.user.email,
  );
  if (!res.ok) {
    let message = "Failed to save the calendar";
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
