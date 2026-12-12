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
      { error: "Pause/resume requires the backend proxy" },
      { status: 501 },
    );
  }

  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}/resume`,
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to resume bot" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
