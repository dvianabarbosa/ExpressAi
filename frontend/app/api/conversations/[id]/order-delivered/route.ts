import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** Marks an order for this conversation as delivered/purchased (operator action) — increments the
 *  customer's purchase count so the bot stops treating them as a first-time buyer. */
export async function POST(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Marking a delivery requires the backend proxy" },
      { status: 501 },
    );
  }
  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}/order-delivered`,
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to mark delivery" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
