import { NextRequest, NextResponse } from "next/server";
import { auth } from "@/lib/auth";
import { backendFetch, backendIsConfigured } from "@/lib/backend";

export async function PATCH(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const session = await auth();
  if (!session?.user?.email) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  if (!backendIsConfigured()) {
    return NextResponse.json(
      { error: "Editing the referral code requires the backend proxy" },
      { status: 501 },
    );
  }

  const body = await req.json().catch(() => ({}));
  const raw = typeof body?.referralCode === "string" ? body.referralCode : "";
  const code = raw.trim().toUpperCase();
  // Empty clears the code; otherwise enforce the domain rule (3..32 letters/digits) up front so the
  // operator gets a clean 400 instead of a backend constraint error.
  if (code.length > 0 && !/^[A-Z0-9]{3,32}$/.test(code)) {
    return NextResponse.json(
      { error: "Referral code must be 3–32 letters or digits" },
      { status: 400 },
    );
  }

  const { id } = await params;
  const res = await backendFetch(
    `/api/conversations/${id}/referral-code`,
    {
      method: "PATCH",
      body: JSON.stringify({ referralCode: code.length === 0 ? null : code }),
    },
    session.user.email,
  );

  if (!res.ok) {
    return NextResponse.json(
      { error: (await res.text()) || "Failed to update referral code" },
      { status: res.status },
    );
  }
  return NextResponse.json(await res.json());
}
