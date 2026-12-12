import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch } from "@/lib/backend";

export async function POST(req: NextRequest) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  const body = await req.json();
  const { botId } = body;

  const res = await backendFetch(
    "/api/whatsapp/coexistence/disconnect",
    {
      method: "POST",
      body: JSON.stringify({ botId }),
    },
    session.user.email,
  );

  if (!res.ok) {
    const text = await res.text();
    const contentType = res.headers.get("content-type") || "";
    if (contentType.includes("application/json")) {
      try {
        return NextResponse.json(JSON.parse(text), { status: res.status });
      } catch {
        // fall through to text passthrough
      }
    }
    return new NextResponse(text || "Disconnect failed", {
      status: res.status,
      headers: { "Content-Type": contentType || "text/plain" },
    });
  }

  return NextResponse.json(await res.json());
}
