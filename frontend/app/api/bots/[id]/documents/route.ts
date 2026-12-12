import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured, backendUrl } from "@/lib/backend";

function backendUnavailable() {
  return NextResponse.json(
    { error: "Bot backend is not configured" },
    { status: 503 },
  );
}

export async function GET(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) return backendUnavailable();

  const { id } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/documents`,
    undefined,
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to load documents" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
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
    console.error("[documents/route] failed to parse multipart body:", err);
    return NextResponse.json(
      { error: "could not parse upload body" },
      { status: 400 },
    );
  }

  // Duck-type check: standalone Next.js builds may use undici's File which doesn't
  // always pass `instanceof File`. See app/api/bots/[id]/assets/catalog/products/images/route.ts for the
  // same workaround.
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
      : "document";

  const forwarded = new FormData();
  forwarded.append("file", file, filename);

  const headers = new Headers();
  const token = process.env.EXPRESSAI_BACKEND_INTERNAL_TOKEN || "";
  headers.set("X-ExpressAi-Internal-Token", token);
  headers.set("X-ExpressAi-User-Email", session.user.email);

  let res: Response;
  try {
    res = await fetch(
      backendUrl(`/api/bots/${encodeURIComponent(id)}/documents`),
      {
        method: "POST",
        headers,
        body: forwarded,
      },
    );
  } catch (err) {
    console.error("[documents/route] backend fetch failed:", err);
    return NextResponse.json(
      { error: "could not reach backend" },
      { status: 502 },
    );
  }

  if (!res.ok) {
    const body = await res.text();
    console.error(
      `[documents/route] backend returned ${res.status}: ${body.slice(0, 500)}`,
    );
    let errorMessage = body || "Failed to upload document";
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
