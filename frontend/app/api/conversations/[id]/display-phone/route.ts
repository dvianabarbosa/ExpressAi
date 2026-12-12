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
      { error: "Editing display phone requires the backend proxy" },
      { status: 501 },
    );
  }

  const body = await req.json().catch(() => ({}));
  const raw = typeof body?.displayPhone === "string" ? body.displayPhone : "";
  const trimmed = raw.trim();
  if (trimmed.length > 10) {
    return NextResponse.json(
      { error: "Phone must be 10 characters or fewer" },
      { status: 400 },
    );
  }

  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}/display-phone`,
    {
      method: "PATCH",
      body: JSON.stringify({ displayPhone: trimmed.length === 0 ? null : trimmed }),
    },
    session.user.email,
  );

  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to update phone" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
