import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** Per-bot WhatsApp admin access: GET link status (+ email prerequisites), DELETE unlink. */

async function forward(id: string, method: "GET" | "DELETE", email: string) {
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/owner-link`,
    { method },
    email,
  );
  if (res.status === 204) {
    return new NextResponse(null, { status: 204 });
  }
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Request failed" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}

export async function GET(
  _req: Request,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  return forward((await params).id, "GET", session.user.email);
}

export async function DELETE(
  _req: Request,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  return forward((await params).id, "DELETE", session.user.email);
}
