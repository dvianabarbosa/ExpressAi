import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string; keyId: string }> };

export async function DELETE(_req: NextRequest, { params }: Params) {
  const { id, keyId } = await params;
  return proxyBackendRoute(`/api/bots/${id}/api-keys/${keyId}`, { method: "DELETE" });
}
