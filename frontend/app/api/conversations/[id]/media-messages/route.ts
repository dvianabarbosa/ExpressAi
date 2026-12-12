import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendIsConfigured, backendUrl } from "@/lib/backend";

// Operator sends an attachment (image/document + optional caption) into a conversation. The
// multipart body is re-posted as-is; headers are built by hand because the shared helper forces
// Content-Type: application/json, which would break the multipart boundary.
export async function POST(
  req: NextRequest,
  { params }: { params: Promise<{ id: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  const { id } = await params;

  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Attachments require the backend proxy" },
      { status: 501 },
    );
  }

  const form = await req.formData();
  const headers = new Headers();
  headers.set(
    "X-ExpressAi-Internal-Token",
    process.env.EXPRESSAI_BACKEND_INTERNAL_TOKEN || "",
  );
  headers.set("X-ExpressAi-User-Email", session.user.email);

  const res = await fetch(backendUrl(`/api/conversations/${id}/media-messages`), {
    method: "POST",
    headers,
    body: form,
  });

  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to send attachment" },
      { status: res.status },
    );
  }

  return NextResponse.json(await res.json());
}
