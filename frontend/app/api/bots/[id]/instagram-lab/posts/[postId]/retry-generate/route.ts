import { NextRequest } from "next/server";
import { proxyLab } from "../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Retries generation for a post whose previous attempt failed before producing any creative.
export async function POST(_req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  return proxyLab(id, `/posts/${encodeURIComponent(postId)}/retry-generate`, { method: "POST" });
}
