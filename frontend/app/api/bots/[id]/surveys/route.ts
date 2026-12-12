import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// A bot's WhatsApp Flow surveys (the Surveys automation): list + create. Creating may publish a
// flow on the bot's WABA. Proxies to the Java backend.

async function extractError(res: Response, fallback: string) {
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
  return message;
}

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
    `/api/bots/${encodeURIComponent(id)}/surveys`,
    { method: "GET" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: await extractError(res, "Failed to load surveys") },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}

export async function POST(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const { id } = await params;
  const body = await req.json();
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/surveys`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: await extractError(res, "Failed to create survey") },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json(), { status: 201 });
}
