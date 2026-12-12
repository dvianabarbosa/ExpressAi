import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured, backendUnavailable } from "@/lib/backend";

const SECURITIES = new Set(["NONE", "STARTTLS", "SSL"]);

// Connect a generic SMTP (send) + optional IMAP (read) email account for a bot — the non-OAuth
// alternative to Gmail. The three imap* fields are optional but must arrive together or not at
// all; the Java backend re-verifies and enforces the same all-or-nothing rule.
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
  const host = typeof body.host === "string" ? body.host.trim() : "";
  const port = Number(body.port);
  const username = typeof body.username === "string" ? body.username.trim() : "";
  const password = typeof body.password === "string" ? body.password : "";
  const fromAddress =
    typeof body.fromAddress === "string" ? body.fromAddress.trim() : "";
  const security = typeof body.security === "string" ? body.security.toUpperCase() : "";

  if (!host || !Number.isInteger(port) || port < 1 || port > 65535 || !username
      || !password || !SECURITIES.has(security)) {
    return NextResponse.json(
      { error: "host, port (1-65535), username, password and a valid security are required" },
      { status: 400 },
    );
  }

  const payload: Record<string, unknown> = { host, port, username, password, fromAddress, security };

  // IMAP (inbox reading) leg: optional, but the three fields must be sent together or not at all.
  const imapHostRaw = typeof body.imapHost === "string" ? body.imapHost.trim() : "";
  const imapPortRaw = body.imapPort;
  const imapSecurityRaw = typeof body.imapSecurity === "string" ? body.imapSecurity.toUpperCase() : "";
  const imapFieldsPresent = [imapHostRaw !== "", imapPortRaw !== undefined && imapPortRaw !== null && imapPortRaw !== "", imapSecurityRaw !== ""];
  const anyImapField = imapFieldsPresent.some(Boolean);
  const allImapFields = imapFieldsPresent.every(Boolean);

  if (anyImapField && !allImapFields) {
    return NextResponse.json(
      { error: "imapHost, imapPort and imapSecurity must be sent together or not at all" },
      { status: 400 },
    );
  }

  if (allImapFields) {
    const imapPort = Number(imapPortRaw);
    if (!imapHostRaw || !Number.isInteger(imapPort) || imapPort < 1 || imapPort > 65535
        || !SECURITIES.has(imapSecurityRaw)) {
      return NextResponse.json(
        { error: "imapHost, imapPort (1-65535) and a valid imapSecurity are required together" },
        { status: 400 },
      );
    }
    payload.imapHost = imapHostRaw;
    payload.imapPort = imapPort;
    payload.imapSecurity = imapSecurityRaw;
  }

  try {
    const res = await backendFetch(
      `/api/bots/${id}/integrations/smtp`,
      { method: "PUT", body: JSON.stringify(payload) },
      session.user.email,
    );
    if (!res.ok) {
      // The backend answers with its JSON envelope {error, message, details}; the owner must
      // see `message` (it now carries the verify failure's root cause), never the raw envelope.
      const respBody = await res.json().catch(() => null);
      return NextResponse.json(
        { error: respBody?.message || "Failed to connect email account" },
        { status: res.status },
      );
    }
    return NextResponse.json(await res.json());
  } catch {
    return backendUnavailable();
  }
}
