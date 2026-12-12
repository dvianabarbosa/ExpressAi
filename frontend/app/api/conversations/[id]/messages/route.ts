import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured, backendUnavailable } from "@/lib/backend";

export async function GET(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const { id } = await params;
  const url = new URL(req.url);

  try {
    const res = await backendFetch(
      `/api/conversations/${id}/messages${url.search}`,
      undefined,
      session.user.email,
    );
    if (!res.ok) {
      return NextResponse.json(
        { error: (await res.text()) || "Failed to load messages" },
        { status: res.status },
      );
    }

    const out = NextResponse.json(await res.json());
    // Propagate the pagination hint so the client knows whether older history remains.
    const hasMore = res.headers.get("X-Has-More-Messages");
    if (hasMore != null) out.headers.set("X-Has-More-Messages", hasMore);
    return out;
  } catch {
    return backendUnavailable();
  }
}

export async function POST(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const { id } = await params;
  const body = await req.json();

  try {
    const res = await backendFetch(
      `/api/conversations/${id}/messages`,
      {
        method: "POST",
        body: JSON.stringify(body),
      },
      session.user.email,
    );

    if (!res.ok) {
      return NextResponse.json(
        { error: (await res.text()) || "Failed to send reply" },
        { status: res.status },
      );
    }

    return NextResponse.json(await res.json());
  } catch {
    return backendUnavailable();
  }
}
