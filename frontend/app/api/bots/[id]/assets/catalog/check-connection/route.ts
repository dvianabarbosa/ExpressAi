import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function POST(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  if (!backendIsConfigured()) return NextResponse.json({ error: "Catalog backend is not configured" }, { status: 503 });
  const { id } = await params;
  const res = await backendFetch(`/api/bots/${encodeURIComponent(id)}/assets/catalog/check-connection`, { method: "POST" }, session.user.email);
  const text = await res.text();
  if (!res.ok) {
    let message = text;
    try { message = JSON.parse(text)?.message ?? text; } catch {}
    return NextResponse.json({ error: message || "Failed to check catalog connection" }, { status: res.status });
  }
  return NextResponse.json(JSON.parse(text));
}
