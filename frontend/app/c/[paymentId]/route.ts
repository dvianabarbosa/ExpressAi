import { NextRequest, NextResponse } from "next/server";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/**
 * Short-URL → Stripe Checkout 302 proxy. The bot hands customers a fragment-free URL
 * (https://<host>/c/<paymentId>) so LLMs and messaging apps don't strip Stripe's #fid…
 * fragment. The backend looks up the stored full Stripe URL and 302s; we relay that
 * redirect verbatim.
 */
export async function GET(
  _req: NextRequest,
  { params }: { params: Promise<{ paymentId: string }> },
) {
  const baseUrl = process.env.NEXTAUTH_URL || _req.nextUrl.origin;
  const { paymentId } = await params;
  if (!backendIsConfigured()) {
    return NextResponse.redirect(new URL("/checkout/cancel", baseUrl));
  }
  const res = await backendFetch(
    `/api/checkout/${encodeURIComponent(paymentId)}`,
    { method: "GET", redirect: "manual" },
  );
  const location = res.headers.get("location");
  if (location) {
    return NextResponse.redirect(location, res.status as 301 | 302 | 303 | 307 | 308);
  }
  // Backend returned something other than a redirect — payment missing or no URL stored.
  return NextResponse.redirect(new URL("/checkout/cancel", baseUrl));
}
