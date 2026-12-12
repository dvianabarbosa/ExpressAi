import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured, backendUnavailable } from "@/lib/backend";

export async function PUT(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const { id } = await params;
  const body = await req.json();
  const { type, enabled } = body;

  if (!type || typeof enabled !== "boolean") {
    return NextResponse.json({ error: "type and enabled are required" }, { status: 400 });
  }

  try {
    const res = await backendFetch(
      `/api/bots/${id}/integrations`,
      {
        method: "PUT",
        body: JSON.stringify({ type, enabled }),
      },
      session.user.email,
    );

    if (!res.ok) {
      return NextResponse.json(
        { error: (await res.text()) || "Failed to update integration" },
        { status: res.status },
      );
    }

    return NextResponse.json(await res.json());
  } catch {
    return backendUnavailable();
  }
}
