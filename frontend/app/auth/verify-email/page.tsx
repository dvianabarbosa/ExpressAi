"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

function VerifyEmailContent() {
  const searchParams = useSearchParams();
  const success = searchParams.get("success") === "true";
  const errorType = searchParams.get("error");
  const emailParam = searchParams.get("email") || "";
  // Plan destination carried through verification (e.g. /dashboard/billing?plan=PRO) so the
  // post-verify sign-in lands the user straight at checkout.
  const callbackUrl = searchParams.get("callbackUrl") || "";
  const { lang } = useLanguage();
  const t = translations[lang];

  const [resending, setResending] = useState(false);
  const [resent, setResent] = useState(false);

  const errorMessage =
    errorType === "expired_token"
      ? t.verifyEmailExpired
      : errorType === "invalid_token"
        ? t.verifyEmailInvalid
        : errorType === "missing_params"
          ? t.verifyEmailMissing
          : errorType
            ? t.authErrorDefault
            : "";

  async function handleResend() {
    if (!emailParam) return;
    setResending(true);
    await fetch("/api/auth/resend-verification", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: emailParam }),
    });
    setResending(false);
    setResent(true);
  }

  return (
    <div className="w-full max-w-sm text-center space-y-4">
      <h1 className="text-2xl font-bold text-zinc-900 dark:text-zinc-100">
        {t.verifyEmailTitle}
      </h1>

      {success && (
        <div className="bg-green-50 border border-green-200 text-green-700 dark:bg-green-900/40 dark:border-green-800 dark:text-green-300 text-sm rounded-lg p-4">
          {t.verifyEmailSuccess}
        </div>
      )}

      {errorMessage && (
        <div className="bg-red-50 border border-red-200 text-red-700 dark:bg-red-900/30 dark:border-red-800 dark:text-red-300 text-sm rounded-lg p-4">
          {errorMessage}
        </div>
      )}

      {errorType === "expired_token" && emailParam && !resent && (
        <button
          onClick={handleResend}
          disabled={resending}
          className="text-sm bg-[#25D366] text-white font-medium rounded-lg px-4 py-2 hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
        >
          {resending ? t.resendingVerification : t.resendVerification}
        </button>
      )}

      {resent && (
        <div className="bg-green-50 border border-green-200 text-green-700 dark:bg-green-900/40 dark:border-green-800 dark:text-green-300 text-sm rounded-lg p-3">
          {t.verificationResent}
        </div>
      )}

      <div>
        <Link
          href={
            callbackUrl && callbackUrl.startsWith("/")
              ? `/auth/signin?callbackUrl=${encodeURIComponent(callbackUrl)}`
              : "/auth/signin"
          }
          className="text-sm text-[#25D366] font-medium hover:underline"
        >
          {t.goToSignIn}
        </Link>
      </div>
    </div>
  );
}

export default function VerifyEmailPage() {
  return (
    <div className="min-h-screen flex items-center justify-center bg-zinc-50 dark:bg-zinc-950 px-4">
      <Suspense>
        <VerifyEmailContent />
      </Suspense>
    </div>
  );
}
