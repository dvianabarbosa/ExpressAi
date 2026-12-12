import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Removes a single conversation from the admin list (a soft-hide handled by the backend, not a hard
// delete). It also drops out of the announcement recipient list, and the backend restores it
// automatically the next time the contact messages us.
export async function DELETE(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Removing a conversation requires the backend proxy" },
      { status: 501 },
    );
  }

  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}`,
    { method: "DELETE" },
    session.user.email,
  );

  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to remove conversation" },
      { status: res.status },
    );
  }
  return NextResponse.json({ success: true });
}
