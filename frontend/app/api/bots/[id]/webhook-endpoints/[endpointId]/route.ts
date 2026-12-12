import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string; endpointId: string }> };

export async function PUT(req: NextRequest, { params }: Params) {
  const { id, endpointId } = await params;
  return proxyBackendRoute(`/api/bots/${id}/webhook-endpoints/${endpointId}`, {
    method: "PUT",
    body: await req.json(),
  });
}

export async function DELETE(_req: NextRequest, { params }: Params) {
  const { id, endpointId } = await params;
  return proxyBackendRoute(`/api/bots/${id}/webhook-endpoints/${endpointId}`, {
    method: "DELETE",
  });
}
