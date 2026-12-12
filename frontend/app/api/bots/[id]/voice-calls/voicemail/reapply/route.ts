import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Re-provisions Meta voicemail on the bot's number. Backend-only: the run happens on the Java
// app's executor; the response is the bot with voicemailStatus PENDING and the panel polls.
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
    return NextResponse.json({ error: "Voicemail requires the platform backend" }, { status: 501 });
  }
  const res = await backendFetch(
    `/api/bots/${id}/voice-calls/voicemail/reapply`,
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    let message = "Failed to re-apply voicemail";
    try {
      const data = await res.json();
      message = data?.message || data?.error || message;
    } catch {
      // non-JSON error body — keep the generic message
    }
    return NextResponse.json({ error: message }, { status: res.status });
  }
  return NextResponse.json(await res.json());
}
