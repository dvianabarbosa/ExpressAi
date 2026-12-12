"use client";

import Link from "next/link";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { branded } from "@/lib/flavor";

export default function LinkFacebookPage() {
  const { lang } = useLanguage();
  const t = translations[lang];

  return (
    <div className="min-h-screen flex items-center justify-center bg-zinc-50 dark:bg-zinc-950 px-4">
      <div className="w-full max-w-sm space-y-6">
        <div className="text-center space-y-2">
          <h1 className="text-2xl font-bold text-zinc-900 dark:text-zinc-100">
            {t.linkFacebookTitle}
          </h1>
          <p className="text-sm text-zinc-600 dark:text-zinc-300">
            {branded(t.linkFacebookBody)}
          </p>
        </div>
        <Link
          href="/auth/signin"
          className="block w-full text-center bg-[#25D366] text-[#052e16] text-sm font-medium px-5 py-2.5 rounded-lg hover:bg-[#1ebe5d] transition-colors"
        >
          {t.linkFacebookAction}
        </Link>
      </div>
    </div>
  );
}
