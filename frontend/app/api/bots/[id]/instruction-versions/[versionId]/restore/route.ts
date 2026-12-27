import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string; versionId: string }> };

export async function POST(_req: NextRequest, { params }: Params) {
  const { id, versionId } = await params;
  return proxyBackendRoute(
    `/api/bots/${encodeURIComponent(id)}/instruction-versions/${encodeURIComponent(versionId)}/restore`,
    { method: "POST" },
  );
}
