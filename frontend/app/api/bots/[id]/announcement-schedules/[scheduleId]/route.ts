import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

function backendUnavailable() {
  return NextResponse.json(
    { error: "Bot backend is not configured" },
    { status: 503 },
  );
}

async function proxyError(res: Response, fallback: string) {
  const text = await res.text();
  let message = text || fallback;
  try {
    const parsed = JSON.parse(text);
    if (parsed && typeof parsed === "object") {
      message = parsed.message || parsed.error || message;
    }
  } catch {
    // not JSON; keep raw text
  }
  return NextResponse.json({ error: message }, { status: res.status });
}

export async function PUT(
  req: NextRequest,
  { params }: { params: Promise<{ id: string; scheduleId: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id, scheduleId } = await params;
  const body = await req.text();
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/announcement-schedules/${encodeURIComponent(scheduleId)}`,
    { method: "PUT", body },
    session.user.email,
  );
  if (!res.ok) return proxyError(res, "Failed to update the announcement schedule");
  return NextResponse.json(await res.json());
}

export async function DELETE(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string; scheduleId: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id, scheduleId } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/announcement-schedules/${encodeURIComponent(scheduleId)}`,
    { method: "DELETE" },
    session.user.email,
  );
  if (!res.ok) return proxyError(res, "Failed to delete the announcement schedule");
  return new NextResponse(null, { status: 204 });
}
