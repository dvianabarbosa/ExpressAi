import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";

/**
 * Diagnostics sink for the Embedded Signup handshake. Meta's popup reports its failures
 * (CANCEL / ERROR) only via postMessage inside the browser, so when the flow breaks before
 * `/onboard` is called the server sees nothing at all — an owner's blocked onboarding once had
 * to be diagnosed from a photo of their screen. This records what the popup actually said.
 *
 * Best-effort by design: the browser fires it and forgets, and a failure here must never affect
 * the connect flow.
 */
export async function POST(request: Request) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  let payload: { botId?: string; stage?: string; detail?: unknown };
  try {
    payload = await request.json();
  } catch {
    return NextResponse.json({ error: "Invalid JSON" }, { status: 400 });
  }

  console.warn(
    "[coexistence] embedded-signup failed",
    JSON.stringify({
      email: session.user.email,
      botId: payload.botId ?? null,
      stage: payload.stage ?? null,
      detail: payload.detail ?? null,
    }),
  );

  return new NextResponse(null, { status: 204 });
}
