import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/**
 * Sends the referrer their share link + how-it-works instructions over WhatsApp. Proxies to the
 * backend, which refuses (with a reason) when the conversation has no referral code or the contact
 * is outside WhatsApp's 24h window.
 */
export async function POST(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Sending the referral kit requires the backend proxy" },
      { status: 501 },
    );
  }

  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}/referral-kit`,
    { method: "POST" },
    session.user.email,
  );

  // Relay the backend's status + JSON body verbatim (200 {sent:true} or 4xx {sent:false,reason}).
  const body = await res.json().catch(() => ({}));
  return NextResponse.json(body, { status: res.status });
}
