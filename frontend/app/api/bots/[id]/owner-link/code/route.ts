import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** Mints this bot's admin-link code (6 digits, 10-min TTL) to text to the bot. */
export async function POST(
  _req: Request,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const { id } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/owner-link/code`,
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Could not create code" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
