import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function PATCH(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Updating marketing opt-out requires the backend proxy" },
      { status: 501 },
    );
  }

  const body = await req.json().catch(() => ({}));
  const optOut = Boolean(body?.optOut);

  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}/marketing-opt-out`,
    { method: "PATCH", body: JSON.stringify({ optOut }) },
    session.user.email,
  );

  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to update marketing opt-out" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
