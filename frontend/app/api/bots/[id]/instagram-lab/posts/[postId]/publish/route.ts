import { NextRequest } from "next/server";
import { proxyLab } from "../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Publishes the post to Instagram right now.
export async function POST(_req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  return proxyLab(id, `/posts/${encodeURIComponent(postId)}/publish`, { method: "POST" });
}
