import { NextRequest } from "next/server";
import { proxyLab } from "../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Cancels a schedule, returning the post to DRAFT.
export async function POST(_req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  return proxyLab(id, `/posts/${encodeURIComponent(postId)}/cancel`, { method: "POST" });
}
