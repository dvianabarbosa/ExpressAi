import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// One WhatsApp Flow survey of a bot: edit + delete. Editing may republish the flow on the bot's
// WABA; deleting retires it. Proxies to the Java backend.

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

export async function PUT(
  req: NextRequest,
  { params }: { params: Promise<{ id: string; surveyId: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const { id, surveyId } = await params;
  const body = await req.json();
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/surveys/${encodeURIComponent(surveyId)}`,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: await extractError(res, "Failed to save survey") },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}

export async function DELETE(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string; surveyId: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const { id, surveyId } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/surveys/${encodeURIComponent(surveyId)}`,
    { method: "DELETE" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: await extractError(res, "Failed to delete survey") },
      { status: res.status },
    );
  }
  return new NextResponse(null, { status: 204 });
}
