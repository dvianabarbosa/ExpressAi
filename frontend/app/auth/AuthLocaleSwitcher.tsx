"use client";

import { DEFAULT_LOCALE_ORDER, useLanguage } from "@/lib/language-context";

const LABELS: Record<string, string> = { en: "English", es: "Español", va: "Valencià" };

/**
 * Auth pages carry no Navbar, so before this there was no way to change language on them:
 * the stored preference was the only input, and someone arriving cold on an invite link —
 * the normal path into an invite-only product — was stuck with Spanish.
 *
 * Deliberately a plain button, never a link: `/auth/*` has no locale-prefixed siblings, so
 * `localeSwitchHref` returns null here and there is nowhere to navigate to. This is the
 * same branch the Navbar's switcher takes on the dashboard, and the pill styling is copied
 * from it so one control does not look like two different products.
 */
export default function AuthLocaleSwitcher() {
  const { lang, setLang, supported } = useLanguage();
  const pills = DEFAULT_LOCALE_ORDER.filter((l) => supported.includes(l));

  return (
    <div className="fixed top-4 right-4 z-10 flex items-center overflow-hidden rounded-lg border border-zinc-200 bg-white text-xs dark:border-zinc-700 dark:bg-zinc-900">
      {pills.map((l) => (
        <button
          key={l}
          onClick={() => setLang(l)}
          aria-label={LABELS[l]}
          aria-current={lang === l ? "true" : undefined}
          className={`px-2.5 py-1.5 font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-[#25D366] ${
            lang === l
              ? "bg-[#25D366] text-[#052e16]"
              : "text-zinc-500 hover:text-zinc-700 dark:text-zinc-400 dark:hover:text-zinc-200"
          }`}
        >
          {l.toUpperCase()}
        </button>
      ))}
    </div>
  );
}
