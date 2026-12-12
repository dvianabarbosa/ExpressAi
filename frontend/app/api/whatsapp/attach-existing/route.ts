import { NextRequest, NextResponse } from "next/server";
import { adminEmail } from "@/lib/admin";
import { backendFetch } from "@/lib/backend";

// Operator only: binds a bot to a number already on a WABA the platform token operates. The
// backend re-checks the operator (expressai.admin.emails) — this check only spares the round trip.
export async function POST(req: NextRequest) {
  const email = await adminEmail();
  if (!email) {
    return NextResponse.json({ error: "Forbidden" }, { status: 403 });
  }

  const { botId, wabaId, phoneNumberId } = await req.json();

  const res = await backendFetch(
    "/api/whatsapp/attach-existing",
    {
      method: "POST",
      body: JSON.stringify({ botId, wabaId, phoneNumberId }),
    },
    email,
  );

  const text = await res.text();
  const contentType = res.headers.get("content-type") || "";
  if (contentType.includes("application/json")) {
    try {
      return NextResponse.json(JSON.parse(text), { status: res.status });
    } catch {
      // fall through to text passthrough
    }
  }
  return new NextResponse(text || (res.ok ? "" : "Attach failed"), {
    status: res.status,
    headers: { "Content-Type": contentType || "text/plain" },
  });
}
