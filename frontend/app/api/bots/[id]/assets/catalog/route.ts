import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

function backendUnavailable() {
  return NextResponse.json(
    { error: "Catalog backend is not configured" },
    { status: 503 },
  );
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
    `/api/bots/${encodeURIComponent(id)}/assets/catalog`,
    undefined,
    session.user.email,
  );
  // 404 here means "bot has no catalog yet" — surface as-is to the client so
  // the UI can show the empty-state with a create button.
  if (!res.ok) {
    const text = await res.text();
    let message = text;
    try { message = JSON.parse(text)?.message ?? text; } catch {}
    return NextResponse.json(
      { error: message || "Failed to load catalog" },
      { status: res.status },
    );
  }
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
  const body = await req.json();
  const mode = typeof body?.mode === "string" ? body.mode.trim().toUpperCase() : "";
  const businessId = typeof body?.businessId === "string" ? body.businessId.trim() : "";
  const name = typeof body?.name === "string" ? body.name.trim() : "";
  const catalogId = typeof body?.catalogId === "string" ? body.catalogId.trim() : "";
  if (mode === "CREATE" && (!businessId || !name)) {
    return NextResponse.json({ error: "businessId and name are required" }, { status: 400 });
  }
  if (mode === "ATTACH" && !catalogId) {
    return NextResponse.json({ error: "catalogId is required" }, { status: 400 });
  }
  if (mode !== "CREATE" && mode !== "ATTACH") {
    return NextResponse.json({ error: "mode must be CREATE or ATTACH" }, { status: 400 });
  }
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/assets/catalog`,
    { method: "POST", body: JSON.stringify({ mode, businessId, name, catalogId }) },
    session.user.email,
  );
  if (!res.ok) {
    const text = await res.text();
    let message = text;
    try { message = JSON.parse(text)?.message ?? text; } catch {}
    return NextResponse.json(
      { error: message || "Failed to attach catalog" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json(), { status: 201 });
}

export async function DELETE(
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
    `/api/bots/${encodeURIComponent(id)}/assets/catalog`,
    { method: "DELETE" },
    session.user.email,
  );
  if (!res.ok) {
    const text = await res.text();
    let message = text;
    try { message = JSON.parse(text)?.message ?? text; } catch {}
    return NextResponse.json(
      { error: message || "Failed to delete catalog" },
      { status: res.status },
    );
  }
  return NextResponse.json({ success: true });
}
