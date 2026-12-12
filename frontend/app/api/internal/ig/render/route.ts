import { timingSafeEqual } from "node:crypto";
import { NextRequest, NextResponse } from "next/server";
import { isUsableAvatar, renderJpeg } from "@/lib/ig-render.mjs";

export const runtime = "nodejs";
export const maxDuration = 30;

/** Compares in time independent of how many leading bytes match, so the header cannot be
 *  guessed a byte at a time by timing the 401. */
function secretMatches(got: string | null, expected: string): boolean {
  if (!got) return false;
  const a = Buffer.from(got, "utf8");
  const b = Buffer.from(expected, "utf8");
  return a.length === b.length && timingSafeEqual(a, b);
}

// Called by the Java backend over the shared network namespace (http://localhost:3001).
// nginx routes everything outside its five /api/... prefixes to this container, so this path
// IS reachable from the internet by default: the secret below and the matching deny in
// deploy/router/nginx.conf.template are both required, not belt-and-braces.
export async function POST(req: NextRequest) {
  const expected = process.env.IG_RENDER_SECRET;
  if (!expected) {
    return NextResponse.json({ error: "renderer not configured" }, { status: 503 });
  }
  if (!secretMatches(req.headers.get("x-expressai-render-secret"), expected)) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  let body: { templateKey?: string; palette?: string; fields?: Record<string, string>; avatarDataUrl?: string; photoDataUrl?: string; brandColors?: { background?: string; text?: string; accent?: string }; pageNumber?: { n?: number; of?: number } };
  try {
    body = await req.json();
  } catch {
    return NextResponse.json({ error: "malformed body" }, { status: 400 });
  }
  if (!body.templateKey || !body.palette) {
    return NextResponse.json({ error: "templateKey and palette are required" }, { status: 400 });
  }
  if (body.palette === "brand") {
    const hex = /^#[0-9a-fA-F]{6}$/;
    const c = body.brandColors;
    if (!c || !hex.test(c.background ?? "") || !hex.test(c.text ?? "") || !hex.test(c.accent ?? "")) {
      return NextResponse.json(
        { error: "the brand palette needs brandColors {background, text, accent} as #rrggbb" },
        { status: 400 },
      );
    }
  }
  // The renderer drops anything that is not an inline image, but say so rather than quietly
  // publishing a logo-less post: an http(s) avatar here is a caller bug, and a fetch we refuse.
  // Loose `!=` catches both undefined AND an explicit null — Java's Jackson has no NON_NULL
  // inclusion policy by default, so "no avatar" can arrive as a literal `avatarDataUrl: null`
  // rather than an absent key; treat that the same as absent instead of 400-ing the common case.
  if (body.avatarDataUrl != null && !isUsableAvatar(body.avatarDataUrl)) {
    return NextResponse.json({ error: "avatarDataUrl must be a data:image/ URL" }, { status: 400 });
  }
  // Same reasoning as avatarDataUrl above: only an inline image is ever assigned to the photo
  // slot's src, so this reuses the same guard rather than opening a second SSRF path.
  if (body.photoDataUrl != null && !isUsableAvatar(body.photoDataUrl)) {
    return NextResponse.json({ error: "photoDataUrl must be a data:image/ URL" }, { status: 400 });
  }
  if (body.pageNumber != null) {
    const { n, of } = body.pageNumber;
    if (!Number.isInteger(n) || !Number.isInteger(of) || n! < 1 || of! < 1 || of! > 10 || n! > of!) {
      return NextResponse.json({ error: "pageNumber must be integers 1 <= n <= of <= 10" }, { status: 400 });
    }
  }

  try {
    const jpeg = await renderJpeg({
      templateKey: body.templateKey,
      palette: body.palette,
      fields: body.fields ?? {},
      avatarDataUrl: body.avatarDataUrl,
      photoDataUrl: body.photoDataUrl,
      // Validated above when palette is "brand"; the renderer re-validates strictly anyway.
      brandColors: body.brandColors as { background: string; text: string; accent: string } | undefined,
      pageNumber: body.pageNumber as { n: number; of: number } | undefined,
    });
    return new NextResponse(new Uint8Array(jpeg), {
      status: 200,
      headers: { "Content-Type": "image/jpeg", "Cache-Control": "no-store" },
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : "render failed";
    // A bad template key or palette is the caller's to fix, so it gets the specific message.
    // Anything else is ours: it names container paths (the template directory, the Chromium
    // binary), so it goes to the log and the caller gets nothing. Never log avatarDataUrl.
    if (/unknown template|not supported/i.test(message)) {
      return NextResponse.json({ error: message }, { status: 400 });
    }
    console.error("[ig-render] render failed", {
      templateKey: body.templateKey,
      palette: body.palette,
      error: err,
    });
    return NextResponse.json({ error: "render failed" }, { status: 500 });
  }
}
