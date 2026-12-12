"use client";

import Link from "next/link";
import { useState } from "react";
import { useSession, signOut } from "next-auth/react";
import {
  useLanguage,
  pick,
  DEFAULT_LOCALE_ORDER,
  type Localized,
  type Lang,
} from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { PRODUCT_NAME } from "@/lib/flavor";
import { BCP47 } from "@/lib/locale-routes";

type MenuItem = { label: Localized; href: string; items?: Localized[] };

interface NavbarProps {
  onMenuToggle?: () => void;
  /** Override the default (food-oriented) marketing menu — e.g. for the HR landing. */
  menu?: MenuItem[];
  /** Override the primary CTA label shown on the right (defaults to "Get started"). */
  ctaLabel?: Localized;
  /** When provided, shows a light/dark theme toggle (e.g. on the HR landing). */
  theme?: "light" | "dark";
  onToggleTheme?: () => void;
  /** Absolute origin for sign-in/sign-up/panel links. The HR landing passes the
   *  HRExpress app URL so auth lands on hrapp.expressai.bot, not the main app. */
  appUrl?: string;
  /** Override the navbar logo text (defaults to this deployment's PRODUCT_NAME).
   *  The HR landing passes "HRExpress" — it is served by the main deployment. */
  brand?: string;
  /** Which language pills to show, in this order. Defaults to every locale the
   *  surrounding `LanguageProvider` declares as supported — the HR landing
   *  declares ["en", "es"], so its VA pill disappears without a prop here. */
  locales?: Lang[];
}

// The landing is one screen plus "how it works" and the WhatsApp close; the shared
// marketing menu (legal and help pages) points at those two anchors only.
const MENU: MenuItem[] = [
  { label: { en: "How it works", es: "Cómo funciona", va: "Com funciona" }, href: "/#how" },
  { label: { en: "Talk to the assistant", es: "Habla con el asistente", va: "Parla amb l'assistent" }, href: "/#contact" },
];

export default function Navbar({ onMenuToggle, menu, ctaLabel, theme, onToggleTheme, appUrl, brand, locales }: NavbarProps) {
  const { data: session } = useSession();
  const { lang, setLang, supported, localeLink, localeSwitchHref } = useLanguage();
  const t = translations[lang];
  const [mobileOpen, setMobileOpen] = useState(false);
  const L = (b: Localized) => pick(b, lang);
  const navMenu = menu ?? MENU;
  // One link policy for the whole page, owned by the provider.
  const href = localeLink;
  const pills = (locales ?? DEFAULT_LOCALE_ORDER).filter((l) => supported.includes(l));
  const appBase = appUrl ?? "";
  const panelBase = appUrl ?? process.env.NEXT_PUBLIC_APP_URL ?? "";
  // Dashboard access is invite-only: the signed-out CTA funnels into the
  // landing's close, where the visitor talks to the assistant on WhatsApp.
  const getStarted = ctaLabel
    ? L(ctaLabel)
    : pick({ es: "Pruébalo", en: "Try it", va: "Prova-ho" }, lang);

  return (
    <nav className="fixed top-0 inset-x-0 z-50 bg-white/95 backdrop-blur border-b border-zinc-200/70 dark:bg-zinc-950/95 dark:border-zinc-800/70">
      <div className="max-w-7xl mx-auto flex items-center justify-between gap-6 px-4 md:px-8 h-[68px]">
        {/* Left: hamburger (optional) + logo */}
        <div className="flex items-center gap-3">
          <button
            onClick={onMenuToggle ?? (() => setMobileOpen((v) => !v))}
            className="md:hidden p-1.5 -ml-1.5 rounded-lg text-zinc-600 hover:text-zinc-900 dark:text-zinc-300 dark:hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
            aria-label="Toggle menu"
            aria-expanded={onMenuToggle ? undefined : mobileOpen}
          >
            <svg className="w-6 h-6" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              {!onMenuToggle && mobileOpen ? (
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
              ) : (
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 6h16M4 12h16M4 18h16" />
              )}
            </svg>
          </button>
          <Link href={href("/")} className="text-xl font-extrabold tracking-tight text-[#25D366]">
            {brand ?? PRODUCT_NAME}
          </Link>
        </div>

        {/* Center: primary nav with mega-menu dropdowns — marketing pages only */}
        {!onMenuToggle && (
        <div className="hidden md:flex items-center gap-7">
          {navMenu.map((m) =>
            m.items ? (
              <div key={m.href} className="relative group">
                <a
                  href={href(m.href)}
                  className="inline-flex items-center gap-1 py-2 text-sm font-medium text-zinc-600 hover:text-zinc-900 dark:text-zinc-300 dark:hover:text-white transition-colors"
                >
                  {L(m.label)}
                  <svg
                    className="w-3.5 h-3.5 text-zinc-400 group-hover:text-zinc-600 transition-transform group-hover:rotate-180"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth={2.2}
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  >
                    <path d="M6 9l6 6 6-6" />
                  </svg>
                </a>
                {/* pt-3 bridges the gap so the panel stays open on hover */}
                <div className="absolute left-1/2 -translate-x-1/2 top-full pt-3 hidden group-hover:block">
                  <div className="w-[26rem] max-w-[90vw] bg-white rounded-xl border border-zinc-200 shadow-xl p-3 grid grid-cols-2 gap-1 dark:bg-zinc-900 dark:border-zinc-700">
                    {m.items.map((it) => (
                      <a
                        key={it.en}
                        href={href(m.href)}
                        className="rounded-lg px-3 py-2 text-sm text-zinc-600 hover:bg-[#25D366]/10 hover:text-zinc-900 dark:text-zinc-300 dark:hover:text-white transition-colors"
                      >
                        {L(it)}
                      </a>
                    ))}
                  </div>
                </div>
              </div>
            ) : (
              <a
                key={m.href}
                href={href(m.href)}
                className="text-sm font-medium text-zinc-600 hover:text-zinc-900 dark:text-zinc-300 dark:hover:text-white transition-colors"
              >
                {L(m.label)}
              </a>
            ),
          )}
        </div>
        )}

        {/* Right: language toggle + auth actions */}
        <div className="flex items-center gap-2 md:gap-3">
          {onToggleTheme && (
            <button
              type="button"
              onClick={onToggleTheme}
              aria-label={theme === "dark" ? "Switch to light mode" : "Switch to dark mode"}
              className="p-2 rounded-lg text-zinc-600 hover:bg-zinc-100 hover:text-zinc-900 dark:text-zinc-300 dark:hover:bg-zinc-800 dark:hover:text-white transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
            >
              {theme === "dark" ? (
                <svg className="w-5 h-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round">
                  <circle cx="12" cy="12" r="5" />
                  <path d="M12 1v2M12 21v2M4.22 4.22l1.42 1.42M18.36 18.36l1.42 1.42M1 12h2M21 12h2M4.22 19.78l1.42-1.42M18.36 5.64l1.42-1.42" />
                </svg>
              ) : (
                <svg className="w-5 h-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round">
                  <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" />
                </svg>
              )}
            </button>
          )}
          <div className="flex items-center border border-zinc-200 rounded-lg overflow-hidden text-xs dark:border-zinc-700">
            {pills.map((l) => {
              const label = { en: "English", es: "Español", va: "Valencià" }[l];
              const current = lang === l ? "true" : undefined;
              const cls = `px-2.5 py-1.5 font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-[#25D366] ${
                lang === l
                  ? "bg-[#25D366] text-[#052e16]"
                  : "text-zinc-500 hover:text-zinc-700 dark:text-zinc-400 dark:hover:text-zinc-200"
              }`;
              // Where locale routes exist the pill is a real link, so the page
              // references its siblings even before any JS runs. Elsewhere
              // (dashboard, HR landing) there is nowhere to link to.
              const target = localeSwitchHref(l);
              return target ? (
                <a
                  key={l}
                  href={target}
                  hrefLang={BCP47[l]}
                  onClick={(e) => {
                    // Client-side: setLang persists the choice, then navigates.
                    if (e.metaKey || e.ctrlKey || e.shiftKey || e.altKey || e.button !== 0) return;
                    e.preventDefault();
                    setLang(l);
                  }}
                  aria-label={label}
                  aria-current={current}
                  className={cls}
                >
                  {l.toUpperCase()}
                </a>
              ) : (
                <button
                  key={l}
                  onClick={() => setLang(l)}
                  aria-label={label}
                  aria-current={current}
                  className={cls}
                >
                  {l.toUpperCase()}
                </button>
              );
            })}
          </div>

          {session ? (
            <>
              <Link
                href={`${panelBase}/`}
                className="hidden sm:inline text-sm font-medium text-zinc-700 hover:text-zinc-900 dark:text-zinc-200 dark:hover:text-white"
              >
                {t.panel}
              </Link>
              <button
                onClick={() => signOut({ callbackUrl: process.env.NEXT_PUBLIC_SITE_URL || "/" })}
                className="text-sm text-zinc-500 hover:text-zinc-700 dark:text-zinc-400 dark:hover:text-zinc-200"
              >
                {t.signOut}
              </button>
              {session.user?.image && (
                <img src={session.user.image} alt="" className="w-8 h-8 rounded-full" />
              )}
            </>
          ) : (
            <>
              <Link
                href={`${appBase}/auth/signin`}
                className="hidden sm:inline text-sm font-medium text-zinc-700 hover:text-zinc-900 dark:text-zinc-200 dark:hover:text-white"
              >
                {t.signIn}
              </Link>
              <a
                href={href("/#contact")}
                className="text-sm font-semibold bg-[#25D366] text-[#052e16] px-4 sm:px-5 py-2.5 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950"
              >
                {getStarted}
              </a>
            </>
          )}
        </div>
      </div>

      {/* Mobile menu (marketing pages only) */}
      {!onMenuToggle && mobileOpen && (
        <div className="md:hidden border-t border-zinc-100 bg-white px-4 py-3 space-y-1 shadow-lg dark:border-zinc-800 dark:bg-zinc-950">
          {navMenu.map((m) => (
            <a
              key={m.href}
              href={href(m.href)}
              onClick={() => setMobileOpen(false)}
              className="block px-2 py-2.5 rounded-lg text-sm font-medium text-zinc-700 hover:bg-[#25D366]/10 dark:text-zinc-200"
            >
              {L(m.label)}
            </a>
          ))}
          <div className="pt-3 mt-2 border-t border-zinc-100 flex flex-col gap-2 dark:border-zinc-800">
            {session ? (
              <>
                <Link
                  href={`${panelBase}/`}
                  onClick={() => setMobileOpen(false)}
                  className="block px-2 py-2.5 rounded-lg text-sm font-medium text-zinc-700 hover:bg-zinc-50 dark:text-zinc-200 dark:hover:bg-zinc-800"
                >
                  {t.panel}
                </Link>
                <button
                  onClick={() => {
                    setMobileOpen(false);
                    signOut({ callbackUrl: process.env.NEXT_PUBLIC_SITE_URL || "/" });
                  }}
                  className="text-left px-2 py-2.5 rounded-lg text-sm text-zinc-500 hover:bg-zinc-50 dark:text-zinc-400 dark:hover:bg-zinc-800"
                >
                  {t.signOut}
                </button>
              </>
            ) : (
              <>
                <Link
                  href={`${appBase}/auth/signin`}
                  onClick={() => setMobileOpen(false)}
                  className="block px-2 py-2.5 rounded-lg text-sm font-medium text-zinc-700 hover:bg-zinc-50 dark:text-zinc-200 dark:hover:bg-zinc-800"
                >
                  {t.signIn}
                </Link>
                <a
                  href={href("/#contact")}
                  onClick={() => setMobileOpen(false)}
                  className="block text-center text-sm font-semibold bg-[#25D366] text-[#052e16] px-4 py-2.5 rounded-lg hover:bg-[#1ebe5d] transition-colors"
                >
                  {getStarted}
                </a>
              </>
            )}
          </div>
        </div>
      )}
    </nav>
  );
}
