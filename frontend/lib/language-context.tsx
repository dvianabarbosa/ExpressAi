"use client";

import { createContext, useContext, useState, useEffect, type ReactNode } from "react";
import { usePathname, useRouter } from "next/navigation";
import { BCP47, LOCALES, type Lang, localeHref, localizedPath } from "@/lib/locale-routes";

export type { Lang };

/**
 * A translated value. `va` is optional so surfaces that deliberately stay
 * bilingual (the HR landing) keep compiling, and so a half-finished
 * translation pass never breaks the build.
 */
export type Localized<T = string> = { en: T; es: T; va?: T };

/** Read a localized value, falling back to Spanish when a locale is missing. */
export function pick<T>(blob: Localized<T>, lang: Lang): T {
  return blob[lang] ?? blob.es;
}

/** Pill order on the language switcher when a surface does not override it. */
const DEFAULT_LOCALE_ORDER: Lang[] = ["en", "es", "va"];

interface LanguageContextValue {
  lang: Lang;
  setLang: (lang: Lang) => void;
  /**
   * The locales this surface is allowed to display, in no particular order.
   * `lang` is always one of them: a stored preference for a locale a surface
   * does not speak (Valencian on the HR landing) is clamped to Spanish.
   */
  supported: Lang[];
  /**
   * True when this surface has real per-locale routes — an `/en` and `/va`
   * sibling of the current URL exist. This is deliberately NOT the same
   * question as "did the URL decide the language?": on the four Spanish
   * canonical pages (`/`, `/privacy-policy`, `/terms-of-service`,
   * `/data-deletion`) localStorage decides the language, yet the prefixed
   * siblings exist and links must point at them. Surfaces without locale
   * routes (the HR landing, the dashboard) get `false`: their `lang` can still
   * become "en"/"va" from a stored preference, but there is nowhere prefixed
   * to link to and switching language must not navigate.
   */
  localeRouted: boolean;
  /**
   * The single link policy for internal hrefs. Every consumer — the shared
   * chrome (Navbar, CookieConsent) and the page bodies alike — must build
   * internal links through this, so one page can never end up with a navbar
   * that stays on the canonical tree while its footer jumps to `/va`.
   *
   * Expects a canonical, unprefixed route literal ("/privacy-policy"), never
   * an already-prefixed path — see `localeHref`.
   */
  localeLink: (path: string) => string;
  /**
   * This same page in another locale, or `null` on surfaces with no locale
   * siblings. The switcher renders a real `<a href>` whenever this returns a
   * path, so the canonical Spanish tree actually references `/en` and `/va` in
   * its served HTML — a `<button>` alone left the prefixed trees orphaned from
   * the entry point crawlers see.
   */
  localeSwitchHref: (lang: Lang) => string | null;
}

const LanguageContext = createContext<LanguageContextValue | null>(null);

export function LanguageProvider({
  children,
  initialLang,
  localeRouted = false,
  supported = LOCALES,
}: {
  children: ReactNode;
  /**
   * Set by the /en and /va route wrappers. Resolves the language on first
   * render only, so the server-rendered HTML is already in the right language.
   * It says nothing about whether locale routes exist — that is `localeRouted`.
   */
  initialLang?: Lang;
  /**
   * Passed by every surface that has `/en` and `/va` siblings, including the
   * unprefixed Spanish canonical pages (that is the point: from `/` the
   * switcher must be able to reach `/va`). Drives both navigation on switch
   * and locale-prefixing of internal links.
   */
  localeRouted?: boolean;
  /**
   * Locales this surface speaks. Defaults to all of them. The HR landing has no
   * Valencian copy and passes `["en", "es"]`, which clamps a stored "va" to
   * Spanish for every consumer at once — no consumer has to remember a prop.
   * Must always contain "es", the fallback.
   */
  supported?: Lang[];
}) {
  const [preferred, setPreferred] = useState<Lang>(initialLang ?? "es");
  const router = useRouter();
  const pathname = usePathname();

  // A preference for a locale this surface does not speak falls back to Spanish.
  const lang = supported.includes(preferred) ? preferred : "es";

  useEffect(() => {
    if (initialLang !== undefined) {
      // A prefixed route: the URL decided. Remember it so the dashboard agrees later.
      localStorage.setItem("lang", initialLang);
      // eslint-disable-next-line react-hooks/set-state-in-effect
      setPreferred(initialLang);
      return;
    }
    // Unprefixed: localStorage wins, deliberately. A returning visitor who chose
    // Valencian sees Valencian at `/`; a crawler carries no localStorage, so `/`
    // still serves Spanish.
    const stored = localStorage.getItem("lang");
    if (stored === "en" || stored === "es" || stored === "va") setPreferred(stored);
  }, [initialLang]);

  function setLang(l: Lang) {
    localStorage.setItem("lang", l);
    setPreferred(l);
    if (!localeRouted) return;
    // Always navigate to the sibling, in both directions: `/` → `/va` as well
    // as `/va` → `/`. Without this the canonical tree never links out to the
    // prefixed one.
    const target = localizedPath(pathname, l);
    if (target === pathname) return;
    // A client-side navigation does not re-run the root layout's lang script,
    // so keep <html lang> in step with where we are going.
    document.documentElement.lang = BCP47[l];
    router.push(target);
  }

  const localeLink = (path: string) => (localeRouted ? localeHref(path, lang) : path);
  const localeSwitchHref = (l: Lang) =>
    localeRouted ? localizedPath(pathname, l) : null;

  return (
    <LanguageContext
      value={{ lang, setLang, supported, localeRouted, localeLink, localeSwitchHref }}
    >
      {children}
    </LanguageContext>
  );
}

export function useLanguage() {
  const ctx = useContext(LanguageContext);
  if (!ctx)
    return {
      lang: "es" as Lang,
      setLang: () => {},
      supported: DEFAULT_LOCALE_ORDER,
      localeRouted: false,
      localeLink: (path: string) => path,
      localeSwitchHref: () => null,
    };
  return ctx;
}

export { DEFAULT_LOCALE_ORDER };
