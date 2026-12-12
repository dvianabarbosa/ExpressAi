import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

async function forward(path: string, init: RequestInit | undefined, email: string, fallback: string, okStatus = 200) {
  const res = await backendFetch(path, init, email);
  const text = await res.text();
  if (!res.ok) {
    let message = text;
    try { message = JSON.parse(text)?.message ?? text; } catch {}
    return NextResponse.json({ error: message || fallback }, { status: res.status });
  }
  return text ? NextResponse.json(JSON.parse(text), { status: okStatus }) : new NextResponse(null, { status: 204 });
}

export async function PATCH(req: NextRequest, { params }: { params: Promise<{ id: string; retailerId: string }> }) {
  const session = await auth();
  if (!session?.user?.email) return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  if (!backendIsConfigured()) return NextResponse.json({ error: "Catalog backend is not configured" }, { status: 503 });
  const { id, retailerId } = await params;
  const body = await req.json();
  return forward(`/api/bots/${encodeURIComponent(id)}/assets/catalog/products/${encodeURIComponent(retailerId)}`,
    { method: "PATCH", body: JSON.stringify(body) }, session.user.email, "Failed to update product");
}

export async function DELETE(_req: NextRequest, { params }: { params: Promise<{ id: string; retailerId: string }> }) {
  const session = await auth();
  if (!session?.user?.email) return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  if (!backendIsConfigured()) return NextResponse.json({ error: "Catalog backend is not configured" }, { status: 503 });
  const { id, retailerId } = await params;
  return forward(`/api/bots/${encodeURIComponent(id)}/assets/catalog/products/${encodeURIComponent(retailerId)}`,
    { method: "DELETE" }, session.user.email, "Failed to delete product");
}
