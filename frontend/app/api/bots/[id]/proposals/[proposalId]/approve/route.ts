import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string; proposalId: string }> };

export async function POST(req: NextRequest, { params }: Params) {
  const { id, proposalId } = await params;
  const body = await req.json().catch(() => undefined);
  return proxyBackendRoute(
    `/api/bots/${encodeURIComponent(id)}/proposals/${encodeURIComponent(proposalId)}/approve`,
    { method: "POST", body },
  );
}
