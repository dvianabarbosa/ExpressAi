import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string; phone: string }> };

export async function PATCH(req: NextRequest, { params }: Params) {
  const { id, phone } = await params;
  const body = await req.json().catch(() => ({}));
  return proxyBackendRoute(
    `/api/bots/${encodeURIComponent(id)}/contacts/${encodeURIComponent(phone)}`,
    { method: "PATCH", body: { muted: body?.muted ?? null, name: body?.name ?? null } },
  );
}

export async function DELETE(_req: NextRequest, { params }: Params) {
  const { id, phone } = await params;
  return proxyBackendRoute(
    `/api/bots/${encodeURIComponent(id)}/contacts/${encodeURIComponent(phone)}`,
    { method: "DELETE" },
  );
}
