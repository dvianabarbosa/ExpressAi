import { NextRequest, NextResponse } from "next/server";
import { prisma } from "@/lib/prisma";

export async function GET(req: NextRequest) {
  const token = req.nextUrl.searchParams.get("token");
  const email = req.nextUrl.searchParams.get("email");
  const callbackUrl = req.nextUrl.searchParams.get("callbackUrl");
  // Carry an internal post-verification destination through to the success page (the plan the user
  // picked on the landing page). Internal paths only, to avoid an open redirect.
  const cbParam =
    callbackUrl && callbackUrl.startsWith("/")
      ? `&callbackUrl=${encodeURIComponent(callbackUrl)}`
      : "";
  const baseUrl = process.env.NEXTAUTH_URL || "http://localhost:3001";
  const redirectBase = `${baseUrl}/auth/verify-email`;

  if (!token || !email) {
    return NextResponse.redirect(`${redirectBase}?error=missing_params`);
  }

  const verificationToken = await prisma.verificationToken.findFirst({
    where: { identifier: email, token },
  });

  if (!verificationToken) {
    return NextResponse.redirect(`${redirectBase}?error=invalid_token`);
  }

  if (verificationToken.expires < new Date()) {
    // Clean up expired token
    await prisma.verificationToken.delete({
      where: {
        identifier_token: {
          identifier: email,
          token,
        },
      },
    });
    return NextResponse.redirect(
      `${redirectBase}?error=expired_token&email=${encodeURIComponent(email)}`
    );
  }

  // Verify email and clean up token
  await prisma.user.update({
    where: { email },
    data: { emailVerified: new Date() },
  });

  await prisma.verificationToken.delete({
    where: {
      identifier_token: {
        identifier: email,
        token,
      },
    },
  });

  return NextResponse.redirect(`${redirectBase}?success=true${cbParam}`);
}
