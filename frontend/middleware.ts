import { auth } from "@/lib/auth";
import { NextResponse } from "next/server";

const APP_HOST = process.env.NEXT_PUBLIC_APP_HOST || "app.expressai.bot";
const HR_HOST = process.env.NEXT_PUBLIC_HR_HOST || "hr.expressai.bot";

export default auth((req) => {
  const host = req.headers.get("host") || "";
  const { pathname } = req.nextUrl;

  // Allow auth pages without authentication
  if (pathname.startsWith("/auth/")) {
    return NextResponse.next();
  }

  // Stripe-redirect landing pages: the customer paying via Stripe is not a logged-in operator,
  // so these must be public AND must not be rewritten to /dashboard/* (which would 404).
  if (pathname.startsWith("/checkout/")) {
    return NextResponse.next();
  }

  // Short checkout URLs /c/<paymentId> → 302 to Stripe. Customer-facing, never authenticated;
  // same exemption as /checkout/ landing pages.
  if (pathname.startsWith("/c/")) {
    return NextResponse.next();
  }

  // Owner-link email confirmation: opened from the confirmation email on whatever device the
  // owner's inbox lives on — usually no session. The token in the URL is the credential; must
  // be public and must not be rewritten to /dashboard/*.
  if (pathname.startsWith("/link-confirm")) {
    return NextResponse.next();
  }

  // HR marketing subdomain (hr.expressai.bot): a standalone landing page for the
  // HR & recruitment WhatsApp bot. Public, no auth. Serve the /hr route at the root
  // and leave everything else (/hr, /auth, /checkout, static, etc.) to resolve normally.
  //
  // NEXTAUTH_URL coerces req.nextUrl.host to the app host, so we must pin the rewrite
  // back to this real host — otherwise it lands on the app host and inherits its auth
  // redirect. We only rewrite "/"; "/hr" itself falls through to next() so there is no
  // rewrite loop.
  if (host === HR_HOST) {
    if (pathname === "/") {
      const url = req.nextUrl.clone();
      url.protocol = "https:";
      url.host = host;
      url.port = "";
      url.pathname = "/hr";
      return NextResponse.rewrite(url);
    }
    // The HR landing has no Valencian copy and is not part of the locale
    // routing. Send locale-prefixed URLs back to the HR root so the main
    // landing can never surface on this domain.
    if (/^\/(en|va)(\/|$)/.test(pathname)) {
      const url = req.nextUrl.clone();
      url.protocol = "https:";
      url.host = host;
      url.port = "";
      url.pathname = "/";
      return NextResponse.redirect(url);
    }
    return NextResponse.next();
  }

  // On app subdomain
  if (host === APP_HOST) {
    // Auth check (skip for /dashboard paths which have their own guard below)
    if (!req.auth && !pathname.startsWith("/dashboard")) {
      const signInUrl = new URL("/auth/signin", req.url);
      signInUrl.searchParams.set("callbackUrl", req.url);
      return NextResponse.redirect(signInUrl);
    }

    // /dashboard paths: serve directly (auth guard for main domain handles these)
    if (pathname.startsWith("/dashboard")) {
      if (!req.auth) {
        const signInUrl = new URL("/auth/signin", req.url);
        signInUrl.searchParams.set("callbackUrl", req.url);
        return NextResponse.redirect(signInUrl);
      }
      return NextResponse.next();
    }

    // Clean URLs → rewrite to /dashboard/...
    const url = req.nextUrl.clone();
    url.pathname = `/dashboard${pathname === "/" ? "" : pathname}`;
    return NextResponse.rewrite(url);
  }

  // On main domain: protect /dashboard routes
  if (pathname.startsWith("/dashboard") && !req.auth) {
    const signInUrl = new URL("/auth/signin", req.url);
    signInUrl.searchParams.set("callbackUrl", req.url);
    return NextResponse.redirect(signInUrl);
  }

  return NextResponse.next();
});

export const config = {
  matcher: [
    "/((?!api|_next/static|_next/image|favicon.ico).*)",
  ],
};
