import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Read-only automations catalog for a bot: the automations it is eligible for (capability-gated)
// with their current enabled state. Proxies to the Java backend.
export async function GET(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    // Without the backend proxy there is no catalog source; return an empty list so the UI degrades
    // gracefully rather than erroring.
    return NextResponse.json([]);
  }
  const { id } = await params;
  const res = await backendFetch(
    `/api/bots/${encodeURIComponent(id)}/automations`,
    { method: "GET" },
    session.user.email,
  );
  if (!res.ok) {
    const text = await res.text();
    let message = text || "Failed to load automations";
    try {
      const parsed = JSON.parse(text);
      if (parsed && typeof parsed === "object") {
        message = parsed.message || parsed.error || message;
      }
    } catch {
      // not JSON; keep raw text
    }
    return NextResponse.json({ error: message }, { status: res.status });
  }
  return NextResponse.json(await res.json());
}
