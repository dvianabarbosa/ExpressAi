import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string }> };

export async function POST(_req: NextRequest, { params }: Params) {
  const { id } = await params;
  return proxyBackendRoute(`/api/bots/${encodeURIComponent(id)}/owner-thread/reset`, { method: "POST" });
}
