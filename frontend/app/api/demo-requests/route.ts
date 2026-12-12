import { NextRequest, NextResponse } from "next/server";
import { prisma } from "@/lib/prisma";
import nodemailer from "nodemailer";
import { CONTACT_EMAIL } from "@/lib/operator-info";

const transporter = nodemailer.createTransport({
  host: process.env.EMAIL_SERVER_HOST,
  port: Number(process.env.EMAIL_SERVER_PORT),
  secure: false,
  auth: {
    user: process.env.EMAIL_SERVER_USER,
    pass: process.env.EMAIL_SERVER_PASSWORD,
  },
});

// Notification recipient. Unset: the request is still stored, no mail goes out.
const TO_EMAIL = CONTACT_EMAIL;

const MAX_NAME = 100;
const MAX_EMAIL = 254;
const MAX_MESSAGE = 5000;
// Same shape the scope form on red4image.com uses: one @, no whitespace, a dot in the domain.
const EMAIL_RE = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

/** Escape text before it goes into the HTML body of the notification email. */
function escapeHtml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

/** Collapse CR/LF so a field can never inject a mail header (subject, reply-to). */
function singleLine(value: string): string {
  return value.replace(/[\r\n]+/g, " ").trim();
}

export async function POST(req: NextRequest) {
  let body: unknown;
  try {
    body = await req.json();
  } catch {
    return NextResponse.json({ error: "Invalid JSON" }, { status: 400 });
  }
  if (typeof body !== "object" || body === null) {
    return NextResponse.json({ error: "Invalid request" }, { status: 400 });
  }
  const raw = body as Record<string, unknown>;

  const name = typeof raw.name === "string" ? singleLine(raw.name) : "";
  const email = typeof raw.email === "string" ? singleLine(raw.email) : "";
  const message = typeof raw.message === "string" ? raw.message.trim() : "";
  const source = typeof raw.source === "string" ? raw.source : "";

  if (!name || !email) {
    return NextResponse.json({ error: "Name and email are required" }, { status: 400 });
  }
  if (name.length > MAX_NAME || message.length > MAX_MESSAGE) {
    return NextResponse.json({ error: "Name or message too long" }, { status: 400 });
  }
  if (email.length > MAX_EMAIL || !EMAIL_RE.test(email)) {
    return NextResponse.json({ error: "Invalid email" }, { status: 400 });
  }

  const label =
    source === "hr"
      ? "HR & Recruitment"
      : source === "hr-app"
        ? "HRExpress dashboard access"
        : source === "app"
          ? "Dashboard access"
          : "General";

  const demoRequest = await prisma.demoRequest.create({
    data: { name, email, message: message || null },
  });

  try {
    if (TO_EMAIL) await transporter.sendMail({
      from: process.env.EMAIL_FROM,
      to: TO_EMAIL,
      replyTo: email,
      subject: `New ${label} demo request from ${name}`,
      text: `New Demo Request (${label})\n\nName: ${name}\nEmail: ${email}\nMessage: ${message || "—"}`,
      html: `
        <h2>New Demo Request</h2>
        <p><strong>Source:</strong> ${escapeHtml(label)}</p>
        <p><strong>Name:</strong> ${escapeHtml(name)}</p>
        <p><strong>Email:</strong> ${escapeHtml(email)}</p>
        <p><strong>Message:</strong> ${message ? escapeHtml(message).replace(/\n/g, "<br>") : "—"}</p>
      `,
    });
  } catch (err) {
    console.error("Email send failed:", err);
  }

  return NextResponse.json(demoRequest, { status: 201 });
}
