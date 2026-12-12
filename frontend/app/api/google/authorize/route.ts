import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

const GOOGLE_AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";

const SCOPES: Record<string, string> = {
  GOOGLE_CALENDAR: "https://www.googleapis.com/auth/calendar",
  GMAIL: "https://www.googleapis.com/auth/gmail.send",
};

export async function GET(req: NextRequest) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  const { searchParams } = req.nextUrl;
  const botId = searchParams.get("botId");
  // GOOGLE is the combined connect (Calendar + Gmail send, one consent); the per-type values
  // are kept as aliases and start the same flow on the backend.
  const type = searchParams.get("type") ?? "GOOGLE";
  const returnTo = searchParams.get("returnTo") ?? "SETTINGS";

  if (!botId || (type !== "GOOGLE" && !SCOPES[type])) {
    return NextResponse.json({ error: "Missing botId or invalid type" }, { status: 400 });
  }
  if (returnTo !== "ASSISTANT" && returnTo !== "SETTINGS") {
    return NextResponse.json({ error: "Invalid returnTo" }, { status: 400 });
  }

  if (backendIsConfigured()) {
    const res = await backendFetch(
      `/api/google/authorize?botId=${encodeURIComponent(botId)}&type=${encodeURIComponent(type)}` +
        `&returnTo=${returnTo}`,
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
      { error: await res.text() || "Failed to start Google OAuth" },
      { status: res.status },
    );
  }

  // Backend-less fallback keeps the old one-integration-per-consent behaviour.
  const legacyType = type === "GOOGLE" ? "GOOGLE_CALENDAR" : type;
  const state = JSON.stringify({ botId, type: legacyType, userId: session.user.id });
  const stateEncoded = Buffer.from(state).toString("base64url");

  const baseUrl = process.env.NEXTAUTH_URL || req.nextUrl.origin;
  const redirectUri = `${baseUrl}/api/google/callback`;

  const params = new URLSearchParams({
    client_id: process.env.GOOGLE_CLIENT_ID!,
    redirect_uri: redirectUri,
    response_type: "code",
    scope: SCOPES[legacyType],
    access_type: "offline",
    prompt: "consent",
    state: stateEncoded,
  });

  return NextResponse.redirect(`${GOOGLE_AUTH_URL}?${params.toString()}`);
}
