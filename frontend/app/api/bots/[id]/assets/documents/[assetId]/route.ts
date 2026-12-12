import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

function backendUnavailable() {
  return NextResponse.json(
    { error: "Bot backend is not configured" },
    { status: 503 },
  );
}

export async function DELETE(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string; assetId: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id, assetId } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/assets/documents/${encodeURIComponent(assetId)}`,
    { method: "DELETE" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to delete document" },
      { status: res.status },
    );
  }
  return NextResponse.json({ success: true });
}
