import { NextRequest } from "next/server";
import { proxyLab } from "../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Edits a post's copy. The backend re-renders the image only when the artboard actually changed
// (template, palette or a field), so a caption-only save costs no Chromium run.
export async function PATCH(req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  const body = await req.text();
  return proxyLab(id, `/posts/${encodeURIComponent(postId)}`, { method: "PATCH", body });
}

// Discards a post. Answers 204 with no body.
export async function DELETE(_req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  return proxyLab(id, `/posts/${encodeURIComponent(postId)}`, { method: "DELETE" });
}
