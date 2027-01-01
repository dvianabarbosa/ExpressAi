import NextAuth, { CredentialsSignin } from "next-auth";
import Google from "next-auth/providers/google";
import Facebook from "next-auth/providers/facebook";
import Credentials from "next-auth/providers/credentials";
import { PrismaAdapter } from "@auth/prisma-adapter";
import { prisma } from "@/lib/prisma";
import { compare } from "bcryptjs";
import { hasChatAccount } from "@/lib/chat-accounts";

class EmailNotVerifiedError extends CredentialsSignin {
  code = "unverified";
}

const useSecureCookies = process.env.NEXTAUTH_URL?.startsWith("https://");
const cookieDomain = process.env.COOKIE_DOMAIN || undefined;
// Per-product cookie namespace. The main app scopes its session cookie to .expressai.bot so
// www + app share the login, but browsers then send that cookie to EVERY subdomain — including
// hrapp, whose different NEXTAUTH_SECRET cannot decrypt it ("no matching decryption secret")
// and whose own same-named cookie collides with it. HRExpress sets AUTH_COOKIE_PREFIX=hrexpress
// so the two products' cookies never share a name; unset = "authjs" = unchanged main behavior.
const cookiePrefix = process.env.AUTH_COOKIE_PREFIX || "authjs";

// @auth/core never validates a provider's clientId/clientSecret (it only checks
// endpoints/issuer and Credentials' authorize()). A blank value still registers the
// provider — it just sends the owner into an "Invalid App ID" page on Google's or
// Facebook's own domain, with nothing logged here. Surface that at startup instead,
// for both OAuth providers alike, so a missing var is loud rather than a support ticket.
// Skip during `next build`: this module loads at build time too, but frontend/Dockerfile
// only declares NEXT_PUBLIC_* build args — the real OAuth vars arrive at container start —
// so without this guard a healthy build logs a false alarm on every image, training the
// operator to ignore it. NEXT_PHASE is Next.js's own documented build-time signal.
if (process.env.NEXT_PHASE !== "phase-production-build") {
  for (const [name, id, secret] of [
    ["Google", process.env.GOOGLE_CLIENT_ID, process.env.GOOGLE_CLIENT_SECRET],
    ["Facebook", process.env.FACEBOOK_CLIENT_ID, process.env.FACEBOOK_CLIENT_SECRET],
  ] as const) {
    if (!id || !secret) {
      console.error(`[auth] ${name} OAuth is misconfigured: missing client id and/or secret env var(s). Sign-in with ${name} will fail on ${name}'s own error page.`);
    }
  }
}

export const { handlers, auth, signIn, signOut } = NextAuth({
  adapter: PrismaAdapter(prisma),
  providers: [
    Google({
      clientId: process.env.GOOGLE_CLIENT_ID!,
      clientSecret: process.env.GOOGLE_CLIENT_SECRET!,
      allowDangerousEmailAccountLinking: true,
    }),
    // Same account-linking posture as Google above: an owner whose Facebook carries the
    // email they already signed up with lands in their existing account rather than a
    // second empty one. The invite-only AllowedEmail gate below bounds who gets in at all.
    Facebook({
      clientId: process.env.FACEBOOK_CLIENT_ID!,
      clientSecret: process.env.FACEBOOK_CLIENT_SECRET!,
      allowDangerousEmailAccountLinking: true,
    }),
    Credentials({
      name: "credentials",
      credentials: {
        email: { label: "Email", type: "email" },
        password: { label: "Password", type: "password" },
      },
      async authorize(credentials) {
        const email = credentials?.email as string | undefined;
        const password = credentials?.password as string | undefined;

        if (!email || !password) return null;

        const user = await prisma.user.findUnique({ where: { email } });
        if (!user || !user.password) return null;

        const isValid = await compare(password, user.password);
        if (!isValid) return null;
        // Only after the password matched, so it tells nobody else that the account exists.
        if (!user.emailVerified) throw new EmailNotVerifiedError();

        return {
          id: user.id,
          name: user.name,
          email: user.email,
          image: user.image,
        };
      },
    }),
  ],
  session: { strategy: "jwt" },
  pages: {
    signIn: "/auth/signin",
  },
  cookies: {
    sessionToken: {
      name: useSecureCookies
        ? `__Secure-${cookiePrefix}.session-token`
        : `${cookiePrefix}.session-token`,
      options: {
        httpOnly: true,
        sameSite: "lax",
        path: "/",
        secure: useSecureCookies,
        domain: cookieDomain,
      },
    },
    callbackUrl: {
      name: useSecureCookies
        ? `__Secure-${cookiePrefix}.callback-url`
        : `${cookiePrefix}.callback-url`,
      options: {
        httpOnly: true,
        sameSite: "lax",
        path: "/",
        secure: useSecureCookies,
        domain: cookieDomain,
      },
    },
    csrfToken: {
      name: useSecureCookies
        ? `__Host-${cookiePrefix}.csrf-token`
        : `${cookiePrefix}.csrf-token`,
      options: {
        httpOnly: true,
        sameSite: "lax",
        path: "/",
        secure: useSecureCookies,
      },
    },
    pkceCodeVerifier: {
      name: useSecureCookies
        ? `__Secure-${cookiePrefix}.pkce.code_verifier`
        : `${cookiePrefix}.pkce.code_verifier`,
      options: {
        httpOnly: true,
        sameSite: "lax",
        path: "/",
        secure: useSecureCookies,
        maxAge: 900,
        domain: cookieDomain,
      },
    },
    state: {
      name: useSecureCookies
        ? `__Secure-${cookiePrefix}.state`
        : `${cookiePrefix}.state`,
      options: {
        httpOnly: true,
        sameSite: "lax",
        path: "/",
        secure: useSecureCookies,
        maxAge: 900,
        domain: cookieDomain,
      },
    },
  },
  callbacks: {
    // Invite-only access: accounts that already exist keep working; an email with
    // no account yet must have been granted access (AllowedEmail) before it can
    // sign in, or have been opened in WhatsApp — everyone else is sent to the request-access page.
    async signIn({ user, account }) {
      const email = user.email?.toLowerCase();
      // Facebook accounts registered with a phone number arrive with no email, and email is
      // the identity this app is keyed on. Explain that rather than failing blankly.
      if (!email) {
        return account?.provider === "facebook" ? "/auth/link-facebook" : false;
      }
      const [existing, allowed] = await Promise.all([
        prisma.user.findUnique({ where: { email }, select: { id: true } }),
        prisma.allowedEmail.findUnique({ where: { email } }),
      ]);
      if (existing || allowed) return true;
      // Google has verified the address, and so has the code typed in the chat.
      if (account?.provider === "google" && (await hasChatAccount(email))) return true;
      // Facebook carries a distinct query param so request-access can show Facebook-specific
      // copy ("your Facebook email may differ...") only to people who actually came from a
      // Facebook attempt — Google and credentials logins land on the same page unmodified.
      return account?.provider === "facebook"
        ? "/auth/request-access?from=facebook"
        : "/auth/request-access";
    },
    async jwt({ token, user }) {
      if (user) {
        token.sub = user.id;
      }
      return token;
    },
    async session({ session, token }) {
      if (token.sub && session.user) {
        session.user.id = token.sub;
      }
      return session;
    },
  },
  events: {
    // Both OAuth providers run with allowDangerousEmailAccountLinking, so a Facebook or
    // Google identity carrying an owner's email is linked into their existing account with
    // no confirmation step and without consulting the AllowedEmail gate — that gate only
    // guards accounts that do not exist yet. The provider's own email verification is the
    // only check in between, so tell the owner a new way into their account now exists.
    //
    // @auth/core fires this event for first-time signups too (the same code path links the
    // account whether the user was just created or matched by email), so skip the case where
    // this provider *is* the account: no other linked account and no password to sign in with.
    // Do not use events.createUser to tell them apart — this version fires it unconditionally,
    // including when an existing user was matched by email (handle-login.js).
    async linkAccount({ user, account }) {
      try {
        if (!user.email) return;
        const [accountCount, record] = await Promise.all([
          prisma.account.count({ where: { userId: user.id } }),
          prisma.user.findUnique({
            where: { id: user.id },
            select: { password: true },
          }),
        ]);
        if (accountCount <= 1 && !record?.password) return;
        // KEEP THIS IMPORT LAZY. middleware.ts imports this module, and middleware runs on
        // the edge runtime, which has no node:stream — the module scope of lib/email builds
        // a nodemailer transport, so importing it at the top of this file makes EVERY request
        // to the site 500 ("The edge runtime does not support Node.js 'stream' module").
        // `next build` does not catch it; only a running server does. Deferring the import to
        // here is safe because this event only ever fires in the Node.js auth route handler.
        const { sendProviderLinkedEmail } = await import("@/lib/email");
        await sendProviderLinkedEmail(user.email, account.provider);
      } catch (error) {
        // The sign-in has already succeeded by the time this runs; a mail or database
        // failure must not turn it into an error page for the owner.
        console.error(
          `[auth] could not send the ${account.provider}-linked notice`,
          error,
        );
      }
    },
  },
});
