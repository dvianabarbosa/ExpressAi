import { NextRequest, NextResponse } from "next/server";
import { adminEmail } from "@/lib/admin";
import { prisma } from "@/lib/prisma";

// Demo and access-request notifications go to the operator contact address, not the admin identity.
async function isAdmin() {
  return (await adminEmail()) !== null;
}

export async function GET() {
  if (!(await isAdmin())) {
    return NextResponse.json({ error: "Forbidden" }, { status: 403 });
  }
  const emails = await prisma.allowedEmail.findMany({
    orderBy: { createdAt: "desc" },
  });
  return NextResponse.json(emails);
}

export async function POST(req: NextRequest) {
  if (!(await isAdmin())) {
    return NextResponse.json({ error: "Forbidden" }, { status: 403 });
  }
  const body = await req.json();
  const email =
    typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  if (!email || !email.includes("@")) {
    return NextResponse.json({ error: "Valid email required" }, { status: 400 });
  }
  const note = typeof body.note === "string" ? body.note.slice(0, 191) : null;
  const allowed = await prisma.allowedEmail.upsert({
    where: { email },
    create: { email, note },
    update: { note },
  });
  return NextResponse.json(allowed, { status: 201 });
}

export async function DELETE(req: NextRequest) {
  if (!(await isAdmin())) {
    return NextResponse.json({ error: "Forbidden" }, { status: 403 });
  }
  const body = await req.json();
  const email =
    typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  if (!email) {
    return NextResponse.json({ error: "Email required" }, { status: 400 });
  }
  await prisma.allowedEmail.deleteMany({ where: { email } });
  return NextResponse.json({ ok: true });
}
