import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

/** Mints account manager-link code to text to the manager number. */
export async function POST() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }
  if (!backendIsConfigured()) {
    return NextResponse.json({ error: "Backend not configured" }, { status: 503 });
  }
  const res = await backendFetch(
    "/api/account/manager-link/code",
    { method: "POST" },
    session.user.email,
  );
  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Could not create code" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
