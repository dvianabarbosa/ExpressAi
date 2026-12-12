import { NextRequest } from "next/server";
import { proxyBackendRoute } from "@/lib/backend-proxy";

export async function GET(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return proxyBackendRoute(`/api/bots/${id}/api-keys`);
}

export async function POST(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return proxyBackendRoute(`/api/bots/${id}/api-keys`, {
    method: "POST",
    body: await req.json(),
  });
}
