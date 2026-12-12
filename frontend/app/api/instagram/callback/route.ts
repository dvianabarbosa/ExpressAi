import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch } from "@/lib/backend";

// Business Login for Instagram lands here (the registered OAuth redirect URI). The state is the
// backend-minted `botId.expiry.nonce.sig`, so the bot id can be recovered from its first segment
// even though Instagram echoes the state opaquely. Completes the connection server-side, then
// bounces back to the bot page with a `?instagram=` flag the card turns into a toast.
export async function GET(req: NextRequest) {
  const params = req.nextUrl.searchParams;
  const code = params.get("code");
  const state = params.get("state") || "";
  const oauthError = params.get("error");
  const botId = state.split(".")[0] || "";

  // Behind nginx req.nextUrl.origin resolves to the container bind address (0.0.0.0:3001) —
  // same public-base fallback as the google/stripe OAuth callbacks.
  const baseUrl = process.env.NEXTAUTH_URL || req.nextUrl.origin;

  const botPage = (flag: string) =>
    NextResponse.redirect(
      new URL(
        botId ? `/dashboard/bots/${botId}?instagram=${flag}` : `/dashboard?instagram=${flag}`,
        baseUrl,
      ),
    );

  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.redirect(new URL("/login", baseUrl));
  }
  if (oauthError || !code || !botId) {
    // The owner cancelled the Instagram dialog, or the redirect is malformed.
    return botPage("cancelled");
  }

  const res = await backendFetch(
    "/api/instagram/connect/complete",
    {
      method: "POST",
      body: JSON.stringify({ botId, code, state }),
    },
    session.user.email,
  );

  if (!res.ok) {
    return botPage(res.status === 409 ? "in-use" : "error");
  }
  return botPage("connected");
}
