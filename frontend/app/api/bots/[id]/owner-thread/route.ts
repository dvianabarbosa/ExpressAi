import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

type Params = { params: Promise<{ id: string }> };

export async function GET(req: NextRequest, { params }: Params) {
  const { id } = await params;
  const after = req.nextUrl.searchParams.get("after");
  const query = after ? `?after=${encodeURIComponent(after)}` : "";
  return proxyBackendRoute(`/api/bots/${encodeURIComponent(id)}/owner-thread${query}`);
}
