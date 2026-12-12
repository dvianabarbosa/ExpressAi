import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch } from "@/lib/backend";

export async function GET(req: NextRequest) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  const botId = req.nextUrl.searchParams.get("botId");
  if (!botId) {
    return NextResponse.json({ error: "botId is required" }, { status: 400 });
  }

  const res = await backendFetch(
    `/api/instagram/connect/start?botId=${encodeURIComponent(botId)}`,
    { method: "GET" },
    session.user.email,
  );

  if (!res.ok) {
    const text = await res.text();
    return new NextResponse(text || "Failed to start Instagram connection", {
      status: res.status,
      headers: { "Content-Type": res.headers.get("content-type") || "text/plain" },
    });
  }

  return NextResponse.json(await res.json());
}
