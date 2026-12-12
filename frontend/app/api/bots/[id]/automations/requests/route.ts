import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Lists this bot's automation requests (newest first). Proxies to the Java backend.
export async function GET(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json([]);
  }
  const { id } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/automations/requests`,
    { method: "GET" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json({ error: "Failed to load requests" }, { status: res.status });
  }
  return NextResponse.json(await res.json());
}

// Files an owner's "suggest a new automation" request. Proxies to the Java backend.
export async function POST(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Suggesting an automation requires the backend proxy" },
      { status: 501 },
    );
  }
  const { id } = await params;
  const body = await req.text();
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/automations/requests`,
    { method: "POST", body },
    session.user.email,
  );
  if (!res.ok) {
    const text = await res.text();
    let message = text || "Failed to submit request";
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
  return NextResponse.json(await res.json());
}
