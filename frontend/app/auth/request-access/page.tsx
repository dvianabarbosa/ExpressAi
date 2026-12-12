"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { branded, IS_HR } from "@/lib/flavor";

function RequestAccessForm() {
  const { lang } = useLanguage();
  const t = translations[lang];
  const searchParams = useSearchParams();
  // Only set when the signIn callback in lib/auth.ts redirected here from the Facebook
  // provider path — everyone else is a brand-new prospect who has never touched Facebook,
  // so the "your Facebook email may differ..." copy would just be confusing noise for them.
  const fromFacebook = searchParams.get("from") === "facebook";

  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const [sent, setSent] = useState(false);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    setLoading(true);

    try {
      const res = await fetch("/api/demo-requests", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name,
          email,
          message,
          source: IS_HR ? "hr-app" : "app",
        }),
      });
      if (!res.ok) {
        setError(t.somethingWentWrong);
        setLoading(false);
        return;
      }
      setSent(true);
    } catch {
      setError(t.somethingWentWrong);
    }
    setLoading(false);
  }

  if (sent) {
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
                d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z"
              />
            </svg>
          </div>
          <h2 className="text-xl font-bold text-zinc-900 dark:text-zinc-100">
            {t.requestAccessSuccessTitle}
          </h2>
          <p className="text-sm text-zinc-600 dark:text-zinc-300">
            {t.requestAccessSuccess}
          </p>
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
        <div className="text-center space-y-2">
          <h1 className="text-2xl font-bold text-zinc-900 dark:text-zinc-100">
            {t.requestAccessTitle}
          </h1>
          <p className="text-sm text-zinc-600 dark:text-zinc-300">
            {branded(t.requestAccessDesc)}
          </p>
          {fromFacebook && (
            <p className="text-sm text-zinc-500 dark:text-zinc-400">
              {t.requestAccessExistingAccount}
            </p>
          )}
        </div>

        {error && (
          <div className="bg-red-50 border border-red-200 text-red-700 dark:bg-red-900/30 dark:border-red-800 dark:text-red-300 text-sm rounded-lg p-3">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label
              htmlFor="name"
              className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1"
            >
              {t.nameLabel}
            </label>
            <input
              id="name"
              type="text"
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="w-full border border-zinc-300 dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-100 dark:placeholder-zinc-500 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[#25D366] focus:border-transparent"
            />
          </div>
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
              htmlFor="message"
              className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1"
            >
              {t.requestAccessMessageLabel}
            </label>
            <textarea
              id="message"
              rows={3}
              value={message}
              onChange={(e) => setMessage(e.target.value)}
              className="w-full border border-zinc-300 dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-100 dark:placeholder-zinc-500 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[#25D366] focus:border-transparent"
            />
          </div>
          <button
            type="submit"
            disabled={loading}
            className="w-full bg-[#25D366] text-white font-medium rounded-lg px-4 py-2.5 text-sm hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
          >
            {loading ? t.requestAccessSending : t.requestAccessSubmit}
          </button>
        </form>

        <p className="text-center text-sm text-zinc-500 dark:text-zinc-400">
          {t.hasAccount}{" "}
          <Link
            href="/auth/signin"
            className="text-[#25D366] font-medium hover:underline"
          >
            {t.signInLink}
          </Link>
        </p>
      </div>
    </div>
  );
}

export default function RequestAccessPage() {
  return (
    <Suspense>
      <RequestAccessForm />
    </Suspense>
  );
}
