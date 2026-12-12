"use client";

import { useEffect, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import { CONTACT_WHATSAPP } from "@/lib/operator-info";

const OPENER = {
  en: "Hi! I'd like to see how ExpressAi works.",
  es: "¡Hola! Quiero ver cómo funciona ExpressAi.",
  va: "Hola! Vull veure com funciona ExpressAi.",
};

const LABEL = {
  en: "Chat with our AI agent on WhatsApp",
  es: "Habla con nuestro agente IA por WhatsApp",
  va: "Parla amb el nostre agent d'IA per WhatsApp",
};

const TOOLTIP = {
  en: "Try the agent",
  es: "Prueba el agente",
  va: "Prova l'agent",
};

/**
 * Build a wa.me link to this instance's product bot (NEXT_PUBLIC_CONTACT_WHATSAPP), optionally
 * with a prefilled opener. Returns null when no number is configured: callers render no
 * WhatsApp call to action at all rather than a link to somebody else's number.
 */
export function waMeHref(text?: string): string | null {
  if (!CONTACT_WHATSAPP) return null;
  const base = `https://wa.me/${CONTACT_WHATSAPP}`;
  return text ? `${base}?text=${encodeURIComponent(text)}` : base;
}

const CONSENT_KEY = "cookie-consent-v1";

/**
 * Always-on WhatsApp entry point. Stays out of the way until the cookie banner
 * is dismissed — both are pinned to the bottom of the viewport, and the banner
 * wins on narrow screens.
 */
export default function WhatsAppFab() {
  const { lang } = useLanguage();
  const [bannerGone, setBannerGone] = useState(false);

  useEffect(() => {
    const check = () => {
      try {
        setBannerGone(Boolean(window.localStorage.getItem(CONSENT_KEY)));
      } catch {
        // Storage blocked: the banner can't persist a choice either, so show the button.
        setBannerGone(true);
      }
    };
    check();
    window.addEventListener("cookie-consent-changed", check);
    window.addEventListener("storage", check);
    return () => {
      window.removeEventListener("cookie-consent-changed", check);
      window.removeEventListener("storage", check);
    };
  }, []);

  const href = waMeHref(pick(OPENER, lang));
  if (!bannerGone || !href) return null;

  const label = pick(LABEL, lang);

  return (
    <a
      href={href}
      target="_blank"
      rel="noopener noreferrer"
      aria-label={label}
      title={label}
      className="group fixed bottom-5 right-5 sm:bottom-6 sm:right-6 z-40 flex items-center gap-3"
    >
      {/* Tooltip pill — desktop only, so the glyph stays a plain tap target on mobile */}
      <span className="hidden md:block rounded-lg bg-zinc-900 text-white text-xs font-medium px-3 py-1.5 shadow-lg opacity-0 translate-x-1 transition-all duration-200 group-hover:opacity-100 group-hover:translate-x-0 group-focus-visible:opacity-100 group-focus-visible:translate-x-0">
        {pick(TOOLTIP, lang)}
      </span>
      <span className="relative flex">
        <span
          aria-hidden="true"
          className="absolute inset-0 rounded-full bg-[#25D366] opacity-40 animate-ping [animation-duration:2.6s] motion-reduce:hidden"
        />
        <span className="relative flex items-center justify-center w-14 h-14 rounded-full bg-[#25D366] text-white shadow-lg shadow-[#25D366]/30 transition-transform duration-200 group-hover:scale-105 group-active:scale-95 group-focus-visible:ring-2 group-focus-visible:ring-[#25D366] group-focus-visible:ring-offset-2">
          <svg viewBox="0 0 24 24" fill="currentColor" className="w-7 h-7" aria-hidden="true">
            <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 0 1-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 0 1-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 0 1 2.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0 0 12.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 0 0 5.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 0 0-3.48-8.413z" />
          </svg>
        </span>
      </span>
    </a>
  );
}
