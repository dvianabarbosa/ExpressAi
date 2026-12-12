import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function GET(req: NextRequest) {
  const baseUrl = process.env.NEXTAUTH_URL || req.nextUrl.origin;

  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.redirect(new URL("/auth/signin", baseUrl));
  }
  if (!backendIsConfigured()) {
    return NextResponse.redirect(new URL("/dashboard", baseUrl));
  }

  // Forward the entire query string (?code=…&state=…&error=…) to the backend, which performs the
  // OAuth exchange and replies with a redirect back to the dashboard. We relay that redirect.
  const res = await backendFetch(
    req.nextUrl.pathname + req.nextUrl.search,
    { method: "GET", redirect: "manual" },
    session.user.email,
  );
  const location = res.headers.get("location");
  if (location) {
    return NextResponse.redirect(location, res.status as 301 | 302 | 303 | 307 | 308);
  }
  return NextResponse.redirect(new URL("/dashboard?stripe=error", baseUrl));
}
