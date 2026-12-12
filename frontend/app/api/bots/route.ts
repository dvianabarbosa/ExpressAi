import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured, backendUnavailable } from "@/lib/backend";
import {
  avatarGlassesSchema,
  avatarHairColorSchema,
  avatarHairSchema,
  avatarMascotSchema,
  avatarUrlSchema,
} from "@/lib/validations";

async function loadBackendBots(email: string) {
  const res = await backendFetch("/api/bots", undefined, email);
  if (!res.ok) {
    throw new Error(await res.text());
  }

  const bots = await res.json();
  if (!Array.isArray(bots)) {
    return [];
  }

  const withCounts = await Promise.all(
    bots.map(async (bot: { id: string }) => {
      const conversationsRes = await backendFetch(
        `/api/bots/${bot.id}/conversations`,
        undefined,
        email,
      );
      const conversations = conversationsRes.ok ? await conversationsRes.json() : [];
      const list = Array.isArray(conversations) ? conversations : [];
      return {
        ...bot,
        _count: {
          conversations: list.length,
          // An unlinked owner thread is never pending owner attention (the backend already
          // reports unread=false for it; belt and braces here).
          unreadConversations: list.filter(
            (c: { unread?: boolean; ownerThread?: boolean }) => c.unread && !c.ownerThread,
          ).length,
        },
      };
    }),
  );

  return withCounts;
}

export async function GET() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  try {
    return NextResponse.json(await loadBackendBots(session.user.email));
  } catch {
    return backendUnavailable();
  }
}

export async function POST(req: NextRequest) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const body = await req.json();
  const { name, personality, avatarUrl, avatarMascot, avatarHair, avatarHairColor, avatarGlasses } = body;

  if (!name || !personality) {
    return NextResponse.json({ error: "Name and personality are required" }, { status: 400 });
  }
  if (!avatarUrlSchema.safeParse(avatarUrl ?? "").success) {
    return NextResponse.json({ error: "Invalid avatar" }, { status: 400 });
  }
  if (avatarMascot != null && !avatarMascotSchema.safeParse(avatarMascot).success) {
    return NextResponse.json({ error: "Invalid avatar" }, { status: 400 });
  }
  if (
    (avatarHair != null && !avatarHairSchema.safeParse(avatarHair).success) ||
    (avatarHairColor != null && !avatarHairColorSchema.safeParse(avatarHairColor).success) ||
    (avatarGlasses != null && !avatarGlassesSchema.safeParse(avatarGlasses).success)
  ) {
    return NextResponse.json({ error: "Invalid avatar" }, { status: 400 });
  }

  try {
    const res = await backendFetch(
      "/api/bots",
      {
        method: "POST",
        body: JSON.stringify({
          name,
          personality,
          avatarUrl: avatarUrl || null,
          avatarMascot: avatarMascot || null,
          avatarHair: avatarHair || null,
          avatarHairColor: avatarHairColor || null,
          avatarGlasses: avatarGlasses || null,
        }),
      },
      session.user.email,
    );

    if (!res.ok) {
      return NextResponse.json(
        { error: (await res.text()) || "Failed to create bot" },
        { status: res.status },
      );
    }

    const bot = await res.json();
    return NextResponse.json({ ...bot, _count: { conversations: 0 } }, { status: 201 });
  } catch {
    return backendUnavailable();
  }
}
