import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

function backendUnavailable() {
  return NextResponse.json(
    { error: "Bot backend is not configured" },
    { status: 503 },
  );
}

// Owner verdict on a pay-first batch day that missed the minimum with paid orders:
// { serviceDate: "YYYY-MM-DD", cook: boolean }. Cancel refunds every paid order via Stripe.
export async function POST(
  req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id } = await params;
  const body = await req.text();
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/batch-preorder/decision`,
    { method: "POST", body },
    session.user.email,
  );
  if (!res.ok) {
    const text = await res.text();
    let message = text || "Failed to apply the batch decision";
    try {
      const parsed = JSON.parse(text);
      if (parsed && typeof parsed === "object") {
        message = parsed.message || parsed.error || message;
      }
    } catch {
      // not JSON; keep raw text
    }
    return NextResponse.json({ error: message }, { status: res.status });
  }
  return NextResponse.json(await res.json());
}
