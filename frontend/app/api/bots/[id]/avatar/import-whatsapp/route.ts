import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

// Replaces the bot avatar with the connected number's current WhatsApp Business profile
// photo. The Graph API call needs the platform WABA token, so this only works through the
// Java backend — there is no Prisma fallback.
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
      { error: "WhatsApp profile sync requires the platform backend" },
      { status: 501 },
    );
  }

  const res = await backendFetch(
    `/api/bots/${id}/avatar/import-whatsapp`,
    { method: "POST" },
    session.user.email,
  );

  if (!res.ok) {
    let message = "Failed to import the WhatsApp profile photo";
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
