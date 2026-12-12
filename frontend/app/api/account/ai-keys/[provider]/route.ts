import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Forwards only, like the credential routes beside it: the key in a PUT body goes straight to the
// backend, is never logged here, and never comes back in a response.

async function forward(
  req: NextRequest,
  params: Promise<{ provider: string }>,
  method: "PUT" | "DELETE",
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }

  const { provider } = await params;
  const res = await backendFetch(
    `/api/account/ai-keys/${encodeURIComponent(provider)}`,
    method === "PUT" ? { method, body: await req.text() } : { method },
    session.user.email,
  );
  if (!res.ok) {
    const text = await res.text();
    let message = text || "Failed to update the AI key";
    let code: string | undefined;
    try {
      const parsed = JSON.parse(text);
      if (parsed && typeof parsed === "object") {
        message = parsed.message || parsed.error || message;
        code = typeof parsed.error === "string" ? parsed.error : undefined;
      }
    } catch {
      // not JSON; keep raw text
    }
    return NextResponse.json({ error: message, code }, { status: res.status });
  }
  if (res.status === 204) {
    return new NextResponse(null, { status: 204 });
  }
  return NextResponse.json(await res.json());
}

export async function PUT(
  req: NextRequest,
  { params }: { params: Promise<{ provider: string }> },
) {
  return forward(req, params, "PUT");
}

export async function DELETE(
  req: NextRequest,
  { params }: { params: Promise<{ provider: string }> },
) {
  return forward(req, params, "DELETE");
}
