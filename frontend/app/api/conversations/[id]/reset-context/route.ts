import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function POST(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Resetting the AI context requires the backend proxy" },
      { status: 501 },
    );
  }

  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}/reset-context`,
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to reset the AI context" },
      { status: res.status },
    );
  }
  return new NextResponse(null, { status: 204 });
}
