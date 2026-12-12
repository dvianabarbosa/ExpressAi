import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function GET() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Bot backend is not configured" },
      { status: 503 },
    );
  }

  // Backend returns a 302 with the Stripe authorize URL in Location; relay it verbatim so the
  // browser ends up at Stripe directly. The platform's STRIPE_OAUTH_REDIRECT_URL must point at
  // this frontend's /api/stripe/connect/callback so the callback proxy sees the session cookie.
  const res = await backendFetch(
    `/api/stripe/connect/authorize`,
    { method: "GET", redirect: "manual" },
    session.user.email,
  );

  if (res.status >= 300 && res.status < 400) {
    const location = res.headers.get("location");
    if (location) {
      return NextResponse.redirect(location, res.status as 301 | 302 | 303 | 307 | 308);
    }
  }

  return NextResponse.json(
    { error: (await res.text()) || "Failed to start Stripe Connect" },
    { status: res.status },
  );
}
