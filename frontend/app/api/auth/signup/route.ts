import { NextResponse } from "next/server";
import { prisma } from "@/lib/prisma";
import { hash } from "bcryptjs";
import { randomBytes } from "crypto";
import { sendVerificationEmail } from "@/lib/email";
import { signupSchema } from "@/lib/validations";

export async function POST(req: Request) {
  try {
    const body = await req.json();
    const parsed = signupSchema.safeParse(body);
    if (!parsed.success) {
      return NextResponse.json(
        { error: parsed.error.issues[0].message },
        { status: 400 }
      );
    }

    const { email, password } = parsed.data;
    // Optional post-verification destination (e.g. /dashboard/billing?plan=PRO from a plan CTA).
    // Internal paths only, to avoid an open redirect via the verification email link.
    const callbackUrl =
      typeof body.callbackUrl === "string" && body.callbackUrl.startsWith("/")
        ? body.callbackUrl
        : undefined;
    const existingUser = await prisma.user.findUnique({ where: { email } });

    // Invite-only: a brand-new email must have been granted access first.
    // Existing accounts (cases 2/3 below) keep their access regardless.
    if (!existingUser) {
      const allowed = await prisma.allowedEmail.findUnique({
        where: { email: email.toLowerCase() },
      });
      if (!allowed) {
        return NextResponse.json(
          { error: "This email doesn't have access yet.", code: "NOT_INVITED" },
          { status: 403 }
        );
      }
    }

    // Case 3: User already has a password (duplicate credentials signup)
    if (existingUser?.password) {
      return NextResponse.json(
        { error: "An account with this email already exists." },
        { status: 409 }
      );
    }

    // Case 2: Existing Google or Facebook user (no password). Never set one here: the caller has
    // not shown that the account is theirs.
    if (existingUser) {
      return NextResponse.json(
        { error: "This account signs in with Google or Facebook.", code: "USE_PROVIDER" },
        { status: 409 }
      );
    }

    const hashedPassword = await hash(password, 12);

    // Case 1: New user — create and send verification email
    await prisma.user.create({
      data: {
        email,
        password: hashedPassword,
      },
    });

    const token = randomBytes(32).toString("hex");
    const expires = new Date(Date.now() + 24 * 60 * 60 * 1000); // 24h

    await prisma.verificationToken.create({
      data: {
        identifier: email,
        token,
        expires,
      },
    });

    await sendVerificationEmail(email, token, callbackUrl);

    return NextResponse.json({ verified: false });
  } catch {
    return NextResponse.json(
      { error: "Something went wrong." },
      { status: 500 }
    );
  }
}
