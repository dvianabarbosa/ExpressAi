import JSZip from "jszip";
import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";
import { slideQuery } from "../../../proxy";

type Params = { params: Promise<{ id: string; postId: string }> };

// Streams the post's image as a file download, so the owner can retouch it before posting.
// The presigned S3 URL is minted and consumed server-side: handing it to the browser as a
// redirect would put a bearer credential in the address bar and history, and a cross-origin
// `<a download>` would navigate instead of downloading anyway.
export async function GET(req: NextRequest, { params }: Params) {
  const { id, postId } = await params;
  // The owner retouches the slide they are looking at, so the download follows `?slide=` too —
  // otherwise a carousel would always hand back its cover and the retouch would go to the wrong
  // image on the way back up.
  const slide = slideQuery(req);
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Bot backend is not configured" }, { status: 503 });
  }

  // `?all=1&count=N` downloads the whole deck as one ZIP (slide-01.jpg …), so a carousel can be
  // retouched in one round-trip instead of N. The client supplies the slide count — there is no
  // single-post read endpoint — and the backend's own per-slide bounds check still refuses an
  // index past the real end, so an inflated count fails loudly rather than zipping garbage.
  if (req.nextUrl.searchParams.get("all") === "1") {
    const countParam = req.nextUrl.searchParams.get("count") ?? "";
    const count = /^\d+$/.test(countParam) ? parseInt(countParam, 10) : 0;
    if (count < 1 || count > 10) {
      return NextResponse.json({ error: "count must be between 1 and 10" }, { status: 400 });
    }
    const zip = new JSZip();
    for (let i = 0; i < count; i++) {
      const mintedSlide = await backendFetch(
        `/api/bots/${encodeURIComponent(id)}/instagram-lab/posts/${encodeURIComponent(postId)}/preview-url?slide=${i}`,
        undefined,
        session.user.email,
      );
      if (!mintedSlide.ok) {
        return NextResponse.json(
          { error: "Could not fetch the image" },
          { status: mintedSlide.status },
        );
      }
      const { url: slideUrl } = (await mintedSlide.json()) as { url?: string };
      if (!slideUrl) {
        return NextResponse.json({ error: "Could not fetch the image" }, { status: 502 });
      }
      const slideImage = await fetch(slideUrl);
      if (!slideImage.ok) {
        return NextResponse.json({ error: "Could not fetch the image" }, { status: 502 });
      }
      zip.file(`slide-${String(i + 1).padStart(2, "0")}.jpg`, await slideImage.arrayBuffer());
    }
    // STORE, not DEFLATE: JPEG bytes do not compress, so deflating only burns CPU on the node.
    const archive = await zip.generateAsync({ type: "nodebuffer", compression: "STORE" });
    return new NextResponse(new Uint8Array(archive), {
      headers: {
        "Content-Type": "application/zip",
        "Content-Disposition": `attachment; filename="instagram-post-${postId.replace(/[^\w.-]/g, "")}.zip"`,
        "Cache-Control": "no-store",
      },
    });
  }

  const minted = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/instagram-lab/posts/${encodeURIComponent(postId)}/preview-url${slide}`,
    undefined,
    session.user.email,
  );
  if (!minted.ok) {
    return NextResponse.json({ error: "Could not fetch the image" }, { status: minted.status });
  }
  const { url } = (await minted.json()) as { url?: string };
  if (!url) {
    return NextResponse.json({ error: "Could not fetch the image" }, { status: 502 });
  }

  const image = await fetch(url);
  if (!image.ok || !image.body) {
    return NextResponse.json({ error: "Could not fetch the image" }, { status: 502 });
  }

  // postId is our own id format, but it rides into a header — keep only benign characters.
  const suffix = slide ? `-${slide.replace(/\D/g, "")}` : "";
  const filename = `instagram-post-${postId.replace(/[^\w.-]/g, "")}${suffix}.jpg`;
  return new NextResponse(image.body, {
    headers: {
      "Content-Type": "image/jpeg",
      "Content-Disposition": `attachment; filename="${filename}"`,
      "Cache-Control": "no-store",
    },
  });
}
