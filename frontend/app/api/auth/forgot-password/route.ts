import { NextResponse } from "next/server";
import { prisma } from "@/lib/prisma";
import { randomBytes } from "crypto";
import { hasChatAccount } from "@/lib/chat-accounts";
import { sendPasswordResetEmail } from "@/lib/email";
import { forgotPasswordSchema } from "@/lib/validations";

export async function POST(req: Request) {
  try {
    const body = await req.json();
    const parsed = forgotPasswordSchema.safeParse(body);
    if (!parsed.success) {
      return NextResponse.json(
        { error: parsed.error.issues[0].message },
        { status: 400 }
      );
    }

    const { email } = parsed.data;

    // Always return generic success to prevent email enumeration
    const genericResponse = NextResponse.json({ ok: true });

    const user = await prisma.user.findUnique({
      where: { email },
      select: { password: true, _count: { select: { accounts: true } } },
    });
    // Users with a password (credentials signup), and accounts opened in WhatsApp, which choose
    // their first one here: only whoever reads the mailbox can. Registering would instead let a
    // stranger pick the password and wait for the owner to confirm the address.
    const firstPassword = !user?.password && !user?._count.accounts && (await hasChatAccount(email));
    if (!user?.password && !firstPassword) {
      return genericResponse;
    }
    if (!user) await prisma.user.create({ data: { email } });

    // Delete any existing reset tokens for this user
    await prisma.verificationToken.deleteMany({
      where: { identifier: email },
    });

    // Create new token with 1h expiry
    const token = randomBytes(32).toString("hex");
    const expires = new Date(Date.now() + 60 * 60 * 1000); // 1 hour

    await prisma.verificationToken.create({
      data: {
        identifier: email,
        token,
        expires,
      },
    });

    await sendPasswordResetEmail(email, token);

    return genericResponse;
  } catch {
    return NextResponse.json(
      { error: "Something went wrong." },
      { status: 500 }
    );
  }
}
