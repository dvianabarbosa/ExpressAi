import { NextResponse } from "next/server";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** Public proxy for the manager-link email confirmation (no session — the owner opens the email
 *  link on any device; the unguessable token is the credential). GET previews, POST confirms. */

async function forward(token: string, method: "GET" | "POST") {
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const res = await backendFetch(
    `/api/manager-link/confirm/${encodeURIComponent(token)}`,
    { method },
  );
  if (!res.ok) {
    return NextResponse.json({ error: "Invalid or expired link" }, { status: res.status });
  }
  return NextResponse.json(await res.json());
}

export async function GET(
  _req: Request,
  { params }: { params: Promise<{ token: string }> },
) {
  return forward((await params).token, "GET");
}

export async function POST(
  _req: Request,
  { params }: { params: Promise<{ token: string }> },
) {
  return forward((await params).token, "POST");
}
