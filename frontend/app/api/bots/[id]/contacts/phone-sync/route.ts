import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string }> };

export async function PUT(req: NextRequest, { params }: Params) {
  const { id } = await params;
  const body = await req.json().catch(() => ({}));
  return proxyBackendRoute(`/api/bots/${encodeURIComponent(id)}/contacts/phone-sync`, {
    method: "PUT",
    body: { enabled: Boolean(body?.enabled) },
  });
}
