import { NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch } from "@/lib/backend";

export async function GET() {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  const res = await backendFetch(
    "/api/whatsapp/coexistence/config",
    undefined,
    session.user.email,
  );

  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to load coexistence config" },
      { status: res.status },
    );
  }

  return NextResponse.json(await res.json());
}
