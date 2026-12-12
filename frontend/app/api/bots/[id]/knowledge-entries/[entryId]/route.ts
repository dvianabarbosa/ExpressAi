import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string; entryId: string }> };

export async function PUT(req: NextRequest, { params }: Params) {
  const { id, entryId } = await params;
  const body = await req.json().catch(() => ({}));
  return proxyBackendRoute(
    `/api/bots/${encodeURIComponent(id)}/knowledge-entries/${encodeURIComponent(entryId)}`,
    { method: "PUT", body },
  );
}

export async function DELETE(_req: NextRequest, { params }: Params) {
  const { id, entryId } = await params;
  return proxyBackendRoute(
    `/api/bots/${encodeURIComponent(id)}/knowledge-entries/${encodeURIComponent(entryId)}`,
    { method: "DELETE" },
  );
}
