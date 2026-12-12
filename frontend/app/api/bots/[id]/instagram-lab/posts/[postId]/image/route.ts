import { NextRequest } from "next/server";
import { proxyLabUpload, slideQuery } from "../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Replaces the post's image with an owner-uploaded JPEG (a retouched export of the render). The
// backend validates format and size and swaps the object under a new storage key.
export async function POST(req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  // `?slide=i` names the carousel slide being replaced; absent, the backend replaces the cover.
  return proxyLabUpload(id, `/posts/${encodeURIComponent(postId)}/image${slideQuery(req)}`, req);
}
