import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** Account-level manager WhatsApp access: GET link status (+ number and email prerequisites), DELETE unlink. */

async function forward(method: "GET" | "DELETE", email: string) {
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const res = await backendFetch(
    "/api/account/manager-link",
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

export async function GET() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  return forward("GET", session.user.email);
}

export async function DELETE() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  return forward("DELETE", session.user.email);
}
