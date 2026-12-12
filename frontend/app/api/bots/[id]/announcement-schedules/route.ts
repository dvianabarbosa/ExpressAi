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

export async function GET(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/announcement-schedules`,
    undefined,
    session.user.email,
  );
  if (!res.ok) return proxyError(res, "Failed to load announcement schedules");
  return NextResponse.json(await res.json());
}

export async function POST(
  req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id } = await params;
  const body = await req.text();
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/announcement-schedules`,
    { method: "POST", body },
    session.user.email,
  );
  if (!res.ok) return proxyError(res, "Failed to create the announcement schedule");
  return NextResponse.json(await res.json());
}
