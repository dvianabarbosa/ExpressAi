import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { botSettingsUpdateSchema } from "@/lib/validations";
import { backendFetch, backendIsConfigured, backendUnavailable } from "@/lib/backend";

function normalizeList(value: unknown) {
  if (Array.isArray(value)) {
    return value;
  }
  if (typeof value === "string") {
    try {
      const parsed = JSON.parse(value);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  }
  return [];
}

async function loadBackendBot(id: string, email: string) {
  const [botRes, integrationsRes, conversationsRes] = await Promise.all([
    backendFetch(`/api/bots/${id}`, undefined, email),
    backendFetch(`/api/bots/${id}/integrations`, undefined, email),
    backendFetch(`/api/bots/${id}/conversations`, undefined, email),
  ]);

  if (!botRes.ok) {
    throw new Error(await botRes.text());
  }

  const bot = await botRes.json();
  const integrations = integrationsRes.ok ? await integrationsRes.json() : [];
  const conversations = conversationsRes.ok ? await conversationsRes.json() : [];

  return {
    ...bot,
    whitelistNumbers: normalizeList(bot.whitelistNumbers),
    emailAllowlist: normalizeList(bot.emailAllowlist),
    integrations: Array.isArray(integrations) ? integrations : [],
    _count: { conversations: Array.isArray(conversations) ? conversations.length : 0 },
  };
}

export async function GET(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const { id } = await params;

  try {
    return NextResponse.json(await loadBackendBot(id, session.user.email));
  } catch {
    return backendUnavailable();
  }
}

export async function PUT(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const { id } = await params;
  const body = await req.json();

  const parsed = botSettingsUpdateSchema.safeParse(body);
  if (!parsed.success) {
    return NextResponse.json(
      { error: "Validation failed", details: parsed.error.flatten().fieldErrors },
      { status: 400 },
    );
  }

  try {
    const res = await backendFetch(
      `/api/bots/${id}`,
      {
        method: "PUT",
        body: JSON.stringify(parsed.data),
      },
      session.user.email,
    );

    if (!res.ok) {
      return NextResponse.json(
        { error: (await res.text()) || "Failed to update bot" },
        { status: res.status },
      );
    }

    // Saved. A failed reload must not be reported as a failed save.
    const saved = await res.json();
    return NextResponse.json(await loadBackendBot(id, session.user.email).catch(() => saved));
  } catch {
    return backendUnavailable();
  }
}

export async function DELETE(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return backendUnavailable();
  }

  const { id } = await params;

  try {
    const res = await backendFetch(`/api/bots/${id}`, { method: "DELETE" }, session.user.email);
    if (!res.ok) {
      return NextResponse.json(
        { error: (await res.text()) || "Failed to delete bot" },
        { status: res.status },
      );
    }
    return NextResponse.json({ success: true });
  } catch {
    return backendUnavailable();
  }
}
