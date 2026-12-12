import { NextRequest } from "next/server";
import { proxyLab } from "../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Schedules the post: a wall-clock local date-time plus the IANA zone it is written in. The zone
// travels with the request because the backend must not guess it.
export async function POST(req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  const body = await req.text();
  return proxyLab(id, `/posts/${encodeURIComponent(postId)}/schedule`, { method: "POST", body });
}
