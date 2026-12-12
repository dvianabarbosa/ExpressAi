import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured, backendUnavailable } from "@/lib/backend";

export async function GET(req: NextRequest) {
  const baseUrl = process.env.NEXTAUTH_URL || req.nextUrl.origin;

  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.redirect(new URL("/auth/signin", baseUrl));
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  try {
    const res = await backendFetch(
      req.nextUrl.pathname + req.nextUrl.search,
      { method: "GET", redirect: "manual" },
      session.user.email,
    );
    const location = res.headers.get("location");
    if (location) {
      return NextResponse.redirect(location, res.status as 301 | 302 | 303 | 307 | 308);
    }
    return NextResponse.json(
      { error: (await res.text()) || "Failed to complete Google OAuth" },
      { status: res.status },
    );
  } catch {
    return backendUnavailable();
  }
}
