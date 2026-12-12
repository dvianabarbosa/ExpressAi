import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendIsConfigured, backendUrl } from "@/lib/backend";

function backendUnavailable() {
  return NextResponse.json(
    { error: "Catalog backend is not configured" },
    { status: 503 },
  );
}

// Multipart upload — we cannot use backendFetch (it sets Content-Type: application/json).
// Forward the multipart body verbatim so the boundary survives.
export async function POST(
  req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id } = await params;

  let formData: FormData;
  try {
    formData = await req.formData();
  } catch (err) {
    console.error("[catalog-products-images/route] failed to parse multipart body:", err);
    return NextResponse.json(
      { error: "could not parse upload body" },
      { status: 400 },
    );
  }

  // Duck-type the Blob — undici's File in standalone builds doesn't always pass
  // `instanceof File`. Same workaround as documents/route.ts.
  const file = formData.get("file") as Blob | null;
  if (
    !file ||
    typeof file === "string" ||
    typeof (file as Blob).arrayBuffer !== "function" ||
    (file as Blob).size === 0
  ) {
    return NextResponse.json({ error: "file is required" }, { status: 400 });
  }

  const filename =
    (file as File).name && (file as File).name.length > 0
      ? (file as File).name
      : "upload";

  const forwarded = new FormData();
  forwarded.append("file", file, filename);

  const headers = new Headers();
  const token = process.env.EXPRESSAI_BACKEND_INTERNAL_TOKEN || "";
  headers.set("X-ExpressAi-Internal-Token", token);
  headers.set("X-ExpressAi-User-Email", session.user.email);

  let res: Response;
  try {
    res = await fetch(
      backendUrl(`/api/bots/${encodeURIComponent(id)}/assets/catalog/products/images`),
      {
        method: "POST",
        headers,
        body: forwarded,
      },
    );
  } catch (err) {
    console.error("[catalog-products-images/route] backend fetch failed:", err);
    return NextResponse.json(
      { error: "could not reach backend" },
      { status: 502 },
    );
  }

  if (!res.ok) {
    const body = await res.text();
    console.error(
      `[catalog-products-images/route] backend returned ${res.status}: ${body.slice(0, 500)}`,
    );
    let errorMessage = body || "Failed to upload item";
    try {
      const parsed = JSON.parse(body);
      if (parsed && typeof parsed === "object") {
        errorMessage = parsed.message || parsed.error || errorMessage;
      }
    } catch {
      // not JSON; use the raw text
    }
    return NextResponse.json({ error: errorMessage }, { status: res.status });
  }
  return NextResponse.json(await res.json(), { status: 201 });
}
