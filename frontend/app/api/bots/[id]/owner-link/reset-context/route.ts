import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** Makes this bot's WhatsApp admin agent forget the owner thread so far (bubbles stay; only the
 *  model's view is cleared). Twin of the owner texting `/reset` to the bot. */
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
    `/api/bots/${encodeURIComponent(id)}/owner-link/reset-context`,
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Could not reset context" },
      { status: res.status },
    );
  }
  return new NextResponse(null, { status: 204 });
}
