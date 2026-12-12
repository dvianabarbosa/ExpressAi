import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

function unavailable() {
  return NextResponse.json({ error: "Bot backend is not configured" }, { status: 503 });
}

async function requireEmail() {
  const session = await auth();
  return session?.user?.email ?? null;
}

export async function GET(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const email = await requireEmail();
  if (!email) return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  if (!backendIsConfigured()) return unavailable();

  const { id } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/batch-preorder/manual-orders`,
    undefined,
    email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to load offline orders" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}

export async function POST(
  req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const email = await requireEmail();
  if (!email) return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  if (!backendIsConfigured()) return unavailable();

  const { id } = await params;
  const body = await req.text();
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/batch-preorder/manual-orders`,
    { method: "POST", body },
    email,
  );
  if (!res.ok) {
    const text = await res.text();
    let message = text || "Failed to add offline order";
    try {
      const parsed = JSON.parse(text);
      if (parsed && typeof parsed === "object") message = parsed.message || parsed.error || message;
    } catch {
      // not JSON; keep raw text
    }
    return NextResponse.json({ error: message }, { status: res.status });
  }
  return NextResponse.json(await res.json());
}
