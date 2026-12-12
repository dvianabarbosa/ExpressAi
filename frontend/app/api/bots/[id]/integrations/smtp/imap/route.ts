import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured, backendUnavailable } from "@/lib/backend";

const SECURITIES = new Set(["NONE", "STARTTLS", "SSL"]);

// Enable or disable inbox reading (IMAP) for an SMTP email account.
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
  const imapHost = typeof body.imapHost === "string" ? body.imapHost.trim() : "";
  const imapPort = Number(body.imapPort);
  const imapSecurity = typeof body.imapSecurity === "string" ? body.imapSecurity.toUpperCase() : "";

  if (!imapHost || !Number.isInteger(imapPort) || imapPort < 1 || imapPort > 65535
      || !SECURITIES.has(imapSecurity)) {
    return NextResponse.json(
      { error: "imapHost, imapPort (1-65535) and a valid imapSecurity are required" },
      { status: 400 },
    );
  }

  const payload: Record<string, unknown> = { imapHost, imapPort, imapSecurity };

  try {
    const res = await backendFetch(
      `/api/bots/${id}/integrations/smtp/imap`,
      { method: "PUT", body: JSON.stringify(payload) },
      session.user.email,
    );
    if (!res.ok) {
      const respBody = await res.json().catch(() => null);
      return NextResponse.json(
        { error: respBody?.message || "Failed to enable inbox reading" },
        { status: res.status },
      );
    }
    return NextResponse.json(await res.json());
  } catch {
    return backendUnavailable();
  }
}

// Disable inbox reading (IMAP) for an SMTP email account.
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
    const res = await backendFetch(
      `/api/bots/${id}/integrations/smtp/imap`,
      { method: "DELETE" },
      session.user.email,
    );
    if (!res.ok) {
      const respBody = await res.json().catch(() => null);
      return NextResponse.json(
        { error: respBody?.message || "Failed to turn off inbox reading" },
        { status: res.status },
      );
    }
    return NextResponse.json(await res.json());
  } catch {
    return backendUnavailable();
  }
}
