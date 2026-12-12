"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

function ResetPasswordForm() {
  const searchParams = useSearchParams();
  const token = searchParams.get("token") || "";
  const email = searchParams.get("email") || "";
  const { lang } = useLanguage();
  const t = translations[lang];

  const [password, setPassword] = useState("");
  const [loading, setLoading] = useState(false);
  const [success, setSuccess] = useState(false);
  const [error, setError] = useState("");

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    setLoading(true);

    try {
      const res = await fetch("/api/auth/reset-password", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ token, email, password }),
      });

      const data = await res.json();

      if (!res.ok) {
        if (data.error === "expired_token") {
          setError(t.resetPasswordExpired);
        } else if (data.error === "invalid_token") {
          setError(t.resetPasswordInvalid);
        } else {
          setError(data.error || t.authErrorDefault);
        }
        setLoading(false);
        return;
      }

      setSuccess(true);
    } catch {
      setError(t.authErrorDefault);
    }
    setLoading(false);
  }

  if (!token || !email) {
    return (
      <div className="w-full max-w-sm text-center space-y-4">
        <div className="bg-red-50 dark:bg-red-900/30 border border-red-200 dark:border-red-800 text-red-700 dark:text-red-300 text-sm rounded-lg p-3">
          {t.resetPasswordInvalid}
        </div>
        <Link
          href="/auth/forgot-password"
          className="inline-block text-sm text-[#25D366] font-medium hover:underline"
        >
          {t.forgotPasswordSubmit}
        </Link>
      </div>
    );
  }

  if (success) {
    return (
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
              d="M5 13l4 4L19 7"
            />
          </svg>
        </div>
        <h2 className="text-xl font-bold text-zinc-900 dark:text-zinc-100">
          {t.resetPasswordSuccess}
        </h2>
        <Link
          href="/auth/signin"
          className="inline-block text-sm text-[#25D366] font-medium hover:underline"
        >
          {t.goToSignIn}
        </Link>
      </div>
    );
  }

  return (
    <div className="w-full max-w-sm space-y-6">
      <div className="text-center">
        <h1 className="text-2xl font-bold text-zinc-900 dark:text-zinc-100">
          {t.resetPasswordTitle}
        </h1>
        <p className="text-sm text-zinc-500 dark:text-zinc-400 mt-2">{t.resetPasswordDesc}</p>
      </div>

      {error && (
        <div className="bg-red-50 dark:bg-red-900/30 border border-red-200 dark:border-red-800 text-red-700 dark:text-red-300 text-sm rounded-lg p-3">
          {error}
        </div>
      )}

      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label
            htmlFor="password"
            className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1"
          >
            {t.newPasswordLabel}
          </label>
          <input
            id="password"
            type="password"
            required
            minLength={8}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="w-full border border-zinc-300 dark:border-zinc-700 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[#25D366] focus:border-transparent"
          />
        </div>
        <button
          type="submit"
          disabled={loading}
          className="w-full bg-[#25D366] text-white font-medium rounded-lg px-4 py-2.5 text-sm hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
        >
          {loading ? t.resetPasswordResetting : t.resetPasswordSubmit}
        </button>
      </form>

      <p className="text-center text-sm text-zinc-500 dark:text-zinc-400">
        <Link
          href="/auth/signin"
          className="text-[#25D366] font-medium hover:underline"
        >
          {t.goToSignIn}
        </Link>
      </p>
    </div>
  );
}

export default function ResetPasswordPage() {
  return (
    <div className="min-h-screen flex items-center justify-center bg-zinc-50 dark:bg-zinc-950 px-4">
      <Suspense>
        <ResetPasswordForm />
      </Suspense>
    </div>
  );
}
