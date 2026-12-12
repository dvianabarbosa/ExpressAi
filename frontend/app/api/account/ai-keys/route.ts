import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Lists the owner's AI keys (provider, status, last four characters). Forwards only: the backend
// never returns a full key, and nothing is stored here.
export async function GET() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }

  const res = await backendFetch(`/api/account/ai-keys`, undefined, session.user.email);
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to load AI keys" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
