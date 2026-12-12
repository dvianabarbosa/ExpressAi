import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

const MAX_FACTS = 20;
const MAX_KEY = 40;
const MAX_VALUE = 200;

/** Replaces what the bot remembers about one customer (spec 2026-09-07 §6). Validates the caps
 *  up front so the owner gets a clean 400 instead of a backend constraint error; the backend
 *  re-validates in code points. */
export async function PUT(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Editing the customer memory requires the backend proxy" },
      { status: 501 },
    );
  }

  const body = await req.json().catch(() => ({}));
  const raw: unknown = body?.facts;
  if (!Array.isArray(raw)) {
    return NextResponse.json({ error: "facts must be an array" }, { status: 400 });
  }
  if (raw.length > MAX_FACTS) {
    return NextResponse.json({ error: `At most ${MAX_FACTS} facts` }, { status: 400 });
  }
  const facts: { key: string; value: string }[] = [];
  for (const entry of raw) {
    const key = typeof entry?.key === "string" ? entry.key.trim() : "";
    const value = typeof entry?.value === "string" ? entry.value.trim() : "";
    if (key.length === 0) {
      return NextResponse.json({ error: "Every fact needs a label" }, { status: 400 });
    }
    if ([...key].length > MAX_KEY || [...value].length > MAX_VALUE) {
      return NextResponse.json(
        { error: `Labels are at most ${MAX_KEY} characters and values ${MAX_VALUE}` },
        { status: 400 },
      );
    }
    facts.push({ key, value });
  }

  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}/memory`,
    { method: "PUT", body: JSON.stringify({ facts }) },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to update the customer memory" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
