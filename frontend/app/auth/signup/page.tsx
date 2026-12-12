"use client";

import { Suspense, useState } from "react";
import { signIn } from "next-auth/react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { branded, FACEBOOK_LOGIN_ENABLED } from "@/lib/flavor";

function SignUpForm() {
  const { lang } = useLanguage();
  const t = translations[lang];
  const searchParams = useSearchParams();
  // Carry an intended destination (e.g. /dashboard/billing?plan=PRO from a landing-page plan CTA)
  // through signup so the user lands where they meant to after authenticating.
  const callbackUrl = searchParams.get("callbackUrl") || "/dashboard";

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [notInvited, setNotInvited] = useState(false);
  const [loading, setLoading] = useState(false);
  const [emailSent, setEmailSent] = useState(false);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    setNotInvited(false);
    setLoading(true);

    try {
      const res = await fetch("/api/auth/signup", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email, password, callbackUrl }),
      });

      const data = await res.json();

      if (!res.ok) {
        setNotInvited(res.status === 403);
        setError(
          res.status === 403
            ? branded(t.authErrorAccessDenied)
            : data.error || t.somethingWentWrong
        );
        setLoading(false);
        return;
      }

      if (data.verified) {
        // Google user who added a password — sign in immediately
        const result = await signIn("credentials", {
          email,
          password,
          redirect: false,
          callbackUrl,
        });
        if (result?.url) {
          window.location.href = result.url;
          return;
        }
      }

      // New user — show "check your email" message
      setEmailSent(true);
    } catch {
      setError(t.somethingWentWrong);
    }
    setLoading(false);
  }

  if (emailSent) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-zinc-50 dark:bg-zinc-950 px-4">
        <div className="w-full max-w-sm text-center space-y-4">
          <div className="w-16 h-16 bg-[#25D366]/10 rounded-full flex items-center justify-center mx-auto">
            <svg
              className="w-8 h-8 text-[#25D366]"
              fill="none"
              stroke="currentColor"
              viewBox="0 0 24 24"
            >
              <path
                strokeLinecap="round"
                strokeLinejoin="round"
                strokeWidth={2}
                d="M3 8l7.89 5.26a2 2 0 002.22 0L21 8M5 19h14a2 2 0 002-2V7a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z"
              />
            </svg>
          </div>
          <h2 className="text-xl font-bold text-zinc-900 dark:text-zinc-100">{t.checkEmail}</h2>
          <p className="text-sm text-zinc-600 dark:text-zinc-300">{t.checkEmailDesc}</p>
          <Link
            href="/auth/signin"
            className="inline-block text-sm text-[#25D366] font-medium hover:underline"
          >
            {t.goToSignIn}
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen flex items-center justify-center bg-zinc-50 dark:bg-zinc-950 px-4">
      <div className="w-full max-w-sm space-y-6">
        <div className="text-center">
          <h1 className="text-2xl font-bold text-zinc-900 dark:text-zinc-100">{t.signUpTitle}</h1>
        </div>

        <div className="bg-[#25D366]/10 border border-[#25D366]/30 text-zinc-700 dark:text-zinc-200 text-sm rounded-lg p-3">
          {branded(t.inviteOnlyNotice)}{" "}
          <Link
            href="/auth/request-access"
            className="font-medium text-[#25D366] hover:underline"
          >
            {t.requestAccessLink}
          </Link>
        </div>

        {error && (
          <div className="bg-red-50 border border-red-200 text-red-700 dark:bg-red-900/30 dark:border-red-800 dark:text-red-300 text-sm rounded-lg p-3">
            {error}
            {notInvited && (
              <Link
                href="/auth/request-access"
                className="block mt-1 font-medium underline"
              >
                {t.requestAccessLink}
              </Link>
            )}
          </div>
        )}

        {FACEBOOK_LOGIN_ENABLED && (
          <button
            onClick={() => signIn("facebook", { callbackUrl })}
            className="w-full flex items-center justify-center gap-3 bg-white border border-zinc-200 dark:bg-zinc-900 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm font-medium text-zinc-700 dark:text-zinc-200 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
          >
            <svg className="w-5 h-5" viewBox="0 0 24 24" aria-hidden="true">
              <path
                d="M24 12.07C24 5.4 18.63 0 12 0S0 5.4 0 12.07C0 18.1 4.39 23.1 10.13 24v-8.44H7.08v-3.49h3.05V9.41c0-3.02 1.79-4.69 4.53-4.69 1.31 0 2.68.24 2.68.24v2.96h-1.51c-1.49 0-1.96.93-1.96 1.89v2.26h3.33l-.53 3.49h-2.8V24C19.61 23.1 24 18.1 24 12.07z"
                fill="#1877F2"
              />
            </svg>
            {t.signInWithFacebook}
          </button>
        )}

        <button
          onClick={() => signIn("google", { callbackUrl })}
          className="w-full flex items-center justify-center gap-3 bg-white border border-zinc-200 dark:bg-zinc-900 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm font-medium text-zinc-700 dark:text-zinc-200 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
        >
          <svg className="w-5 h-5" viewBox="0 0 24 24">
            <path
              d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92a5.06 5.06 0 0 1-2.2 3.32v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.1z"
              fill="#4285F4"
            />
            <path
              d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"
              fill="#34A853"
            />
            <path
              d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z"
              fill="#FBBC05"
            />
            <path
              d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"
              fill="#EA4335"
            />
          </svg>
          {t.signInWithGoogle}
        </button>

        <div className="relative">
          <div className="absolute inset-0 flex items-center">
            <div className="w-full border-t border-zinc-200 dark:border-zinc-700" />
          </div>
          <div className="relative flex justify-center text-xs">
            <span className="bg-zinc-50 dark:bg-zinc-950 px-2 text-zinc-500 dark:text-zinc-400">
              {t.orContinueWith}
            </span>
          </div>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label
              htmlFor="email"
              className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1"
            >
              {t.emailLabel}
            </label>
            <input
              id="email"
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="w-full border border-zinc-300 dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-100 dark:placeholder-zinc-500 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[#25D366] focus:border-transparent"
            />
          </div>
          <div>
            <label
              htmlFor="password"
              className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1"
            >
              {t.passwordLabel}
            </label>
            <input
              id="password"
              type="password"
              required
              minLength={8}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="w-full border border-zinc-300 dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-100 dark:placeholder-zinc-500 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[#25D366] focus:border-transparent"
            />
          </div>
          <button
            type="submit"
            disabled={loading}
            className="w-full bg-[#25D366] text-white font-medium rounded-lg px-4 py-2.5 text-sm hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
          >
            {loading ? t.creatingAccount : t.signUpButton}
          </button>
        </form>

        <p className="text-center text-sm text-zinc-500 dark:text-zinc-400">
          {t.hasAccount}{" "}
          <Link
            href={
              callbackUrl === "/dashboard"
                ? "/auth/signin"
                : `/auth/signin?callbackUrl=${encodeURIComponent(callbackUrl)}`
            }
            className="text-[#25D366] font-medium hover:underline"
          >
            {t.signInLink}
          </Link>
        </p>
      </div>
    </div>
  );
}

export default function SignUpPage() {
  return (
    <Suspense>
      <SignUpForm />
    </Suspense>
  );
}
