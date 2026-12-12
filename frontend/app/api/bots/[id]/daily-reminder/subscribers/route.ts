import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function GET(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ count: 0 });
  }

  const { id } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/daily-reminder/subscribers`,
    undefined,
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to load subscriber count" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
