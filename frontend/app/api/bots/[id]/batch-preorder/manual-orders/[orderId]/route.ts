import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function DELETE(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string; orderId: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Bot backend is not configured" }, { status: 503 });
  }

  const { id, orderId } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/batch-preorder/manual-orders/${encodeURIComponent(orderId)}`,
    { method: "DELETE" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to delete offline order" },
      { status: res.status },
    );
  }
  return new NextResponse(null, { status: 204 });
}
