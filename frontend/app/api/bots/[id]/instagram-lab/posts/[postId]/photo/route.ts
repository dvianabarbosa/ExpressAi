import { NextRequest } from "next/server";
import { proxyLabUpload, slideQuery } from "../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Replaces one slide's underlying photo with an owner upload — JPEG or PNG — and re-renders that
// slide from it. Distinct from `.../image`, which swaps the whole rendered composite instead.
export async function POST(req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  // `?slide=i` names the carousel slide being replaced; absent, the backend targets the cover.
  return proxyLabUpload(id, `/posts/${encodeURIComponent(postId)}/photo${slideQuery(req)}`, req);
}
