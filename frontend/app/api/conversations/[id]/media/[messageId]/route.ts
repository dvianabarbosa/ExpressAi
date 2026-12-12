import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Streams a chat message's archived media (image preview / document download) from the backend.
export async function GET(
  _req: NextRequest,
  { params }: { params: Promise<{ id: string; messageId: string }> },
) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  const { id, messageId } = await params;

  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Media requires the backend proxy" },
      { status: 501 },
    );
  }

  const res = await backendFetch(
    `/api/conversations/${id}/media/${messageId}`,
    undefined,
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: "Media not found" },
      { status: res.status },
    );
  }

  const headers = new Headers();
  for (const name of ["Content-Type", "Content-Disposition", "Cache-Control"]) {
    const value = res.headers.get(name);
    if (value) headers.set(name, value);
  }
  return new NextResponse(res.body, { status: 200, headers });
}
