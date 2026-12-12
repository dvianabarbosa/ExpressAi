import { NextRequest } from "next/server";
import { proxyLab, slideQuery } from "../../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Regenerates one slide's photo from its stored image_brief and re-renders that slide. No file
// rides this request, so it goes through the plain JSON proxy rather than proxyLabUpload.
export async function POST(req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  // `?slide=i` names the carousel slide being regenerated; absent, the backend targets the cover.
  return proxyLab(
    id,
    `/posts/${encodeURIComponent(postId)}/photo/regenerate${slideQuery(req)}`,
    { method: "POST" },
  );
}
