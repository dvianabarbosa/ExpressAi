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
  req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/templates`,
    undefined,
    session.user.email,
  );
  if (!res.ok) return proxyError(res, "Failed to load templates");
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
    `/api/bots/${encodeURIComponent(id)}/templates`,
    { method: "POST", body },
    session.user.email,
  );
  if (!res.ok) return proxyError(res, "Failed to create template");
  return NextResponse.json(await res.json());
}

export async function DELETE(
  req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id } = await params;
  const name = req.nextUrl.searchParams.get("name") ?? "";
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/templates?name=${encodeURIComponent(name)}`,
    { method: "DELETE" },
    session.user.email,
  );
  if (!res.ok) return proxyError(res, "Failed to delete template");
  return new NextResponse(null, { status: 204 });
}
