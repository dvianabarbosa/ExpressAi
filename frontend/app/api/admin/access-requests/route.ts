import { NextResponse } from "next/server";
import { Prisma } from "@prisma/client";
import { adminEmail } from "@/lib/admin";
import { prisma } from "@/lib/prisma";

const LIMIT = 500;

interface Person {
  email: string;
  name: string | null;
  message: string | null;
  date: string;
  status: "waiting" | "approved" | "joined";
  requested: boolean;
}

const normalize = (email: string) => email.trim().toLowerCase();

export async function GET() {
  if ((await adminEmail()) === null) {
    return NextResponse.json({ error: "Forbidden" }, { status: 403 });
  }

  const [requests, newestAllowed] = await Promise.all([
    prisma.demoRequest.findMany({
      orderBy: { createdAt: "desc" },
      take: LIMIT,
      select: { email: true, name: true, message: true, createdAt: true },
    }),
    prisma.allowedEmail.findMany({
      orderBy: { createdAt: "desc" },
      take: LIMIT,
      select: { email: true, createdAt: true },
    }),
  ]);

  const byEmail = new Map<string, { person: Omit<Person, "status">; time: number }>();
  for (const r of requests) {
    const email = normalize(r.email);
    if (byEmail.has(email)) continue;
    byEmail.set(email, {
      person: { email, name: r.name, message: r.message, date: r.createdAt.toISOString(), requested: true },
      time: r.createdAt.getTime(),
    });
  }

  const requestedEmails = [...byEmail.keys()];
  const grantedAt = new Map<string, Date>();
  for (const a of newestAllowed) grantedAt.set(normalize(a.email), a.createdAt);
  const olderGrants = requestedEmails.length
    ? await prisma.allowedEmail.findMany({
        where: { email: { in: requestedEmails } },
        select: { email: true, createdAt: true },
      })
    : [];
  for (const a of olderGrants) grantedAt.set(normalize(a.email), a.createdAt);

  for (const [email, createdAt] of grantedAt) {
    if (byEmail.has(email)) continue;
    byEmail.set(email, {
      person: { email, name: null, message: null, date: createdAt.toISOString(), requested: false },
      time: createdAt.getTime(),
    });
  }

  const emails = [...byEmail.keys()];
  const users = emails.length
    ? await prisma.$queryRaw<{ email: string }[]>(
        Prisma.sql`SELECT lower("email") AS email FROM "User" WHERE lower("email") = ANY(${emails}::text[])`,
      )
    : [];
  const joined = new Set(users.map((u) => u.email));

  const people: Person[] = [...byEmail.values()]
    .sort((a, b) => b.time - a.time)
    .map(({ person }) => ({
      ...person,
      status: joined.has(person.email) ? "joined" : grantedAt.has(person.email) ? "approved" : "waiting",
    }));

  return NextResponse.json({
    people,
    truncated: requests.length === LIMIT || newestAllowed.length === LIMIT,
  });
}
