import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

// Muted contacts (spec 2026-09-09): the directory lives only in the Java backend.
type Params = { params: Promise<{ id: string }> };

export async function GET(_req: NextRequest, { params }: Params) {
  const { id } = await params;
  return proxyBackendRoute(`/api/bots/${encodeURIComponent(id)}/contacts`);
}

export async function POST(req: NextRequest, { params }: Params) {
  const { id } = await params;
  const body = await req.json().catch(() => ({}));
  return proxyBackendRoute(`/api/bots/${encodeURIComponent(id)}/contacts`, {
    method: "POST",
    body: { phone: typeof body?.phone === "string" ? body.phone : "", name: body?.name ?? null },
  });
}
