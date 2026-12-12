import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string }> };

export async function DELETE(_req: NextRequest, { params }: Params) {
  const { id } = await params;
  return proxyBackendRoute(`/api/conversations/${encodeURIComponent(id)}/supervisor-note`, {
    method: "DELETE",
  });
}
