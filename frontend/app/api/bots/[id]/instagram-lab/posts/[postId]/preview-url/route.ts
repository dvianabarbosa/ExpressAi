import { NextRequest } from "next/server";
import { proxyLab, slideQuery } from "../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Mints a short-lived presigned GET for the post's rendered JPEG. The URL is a bearer credential
// for that object and expires, so the dashboard asks for a fresh one after every edit rather than
// holding on to the last one.
export async function GET(req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  // `?slide=i` picks one image out of a carousel; absent, the backend defaults to the cover.
  return proxyLab(id, `/posts/${encodeURIComponent(postId)}/preview-url${slideQuery(req)}`);
}
