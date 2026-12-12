import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string }> };

export async function GET(_req: NextRequest, { params }: Params) {
  const { id } = await params;
  return proxyBackendRoute(`/api/bots/${encodeURIComponent(id)}/knowledge-entries`);
}

export async function POST(req: NextRequest, { params }: Params) {
  const { id } = await params;
  const body = await req.json().catch(() => ({}));
  return proxyBackendRoute(`/api/bots/${encodeURIComponent(id)}/knowledge-entries`, { method: "POST", body });
}
