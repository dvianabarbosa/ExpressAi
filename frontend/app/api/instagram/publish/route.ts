import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch } from "@/lib/backend";

export async function POST(req: NextRequest) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  const { botId, imageUrl, caption } = await req.json();

  const res = await backendFetch(
    "/api/instagram/publish",
    {
      method: "POST",
      body: JSON.stringify({ botId, imageUrl, caption }),
    },
    session.user.email,
  );

  if (!res.ok) {
    const text = await res.text();
    return new NextResponse(text || "Failed to publish to Instagram", {
      status: res.status,
      headers: { "Content-Type": res.headers.get("content-type") || "text/plain" },
    });
  }

  return NextResponse.json(await res.json());
}
