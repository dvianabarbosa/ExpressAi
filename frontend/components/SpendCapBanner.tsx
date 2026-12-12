"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";

/** This month's platform AI spend against the account's allowance (specs spend-cap and
 *  ai-provider-keys), micro-USD. `capMicros` is null for an account with no allowance: sponsored,
 *  or still in its notice period. Shared with the billing page. */
export interface SpendBudget {
  spentMicros: number;
  capMicros: number | null;
  percentUsed: number;
  reached: boolean;
  resetsAt: string;
  /** What the platform paid; owner-paid spend is never counted. */
  platformSpentMicros?: number;
  /** Providers with a working key of the owner's. */
  ownKeys?: string[];
  /** Providers whose key the provider refused. */
  failingKeys?: string[];
  /** End of the notice period of an account that was uncapped before own keys, or null. */
  graceUntil?: string | null;
}

const WARN_PERCENT = 80;

/** Fired on `window` after an owner saves or removes an AI key. */
export const AI_KEYS_CHANGED = "expressai:ai-keys-changed";

const COPY = {
  en: {
    warn: (pct: number, cap: string) =>
      `You've used ${pct}% of this month's free ${cap} AI allowance. When it runs out, AI replies pause until the 1st unless you add your own Anthropic key.`,
    reached: (cap: string, date: string) =>
      `Your free ${cap} monthly AI allowance is used up. AI replies are paused until ${date}; add your own Anthropic key to keep them going, or answer customers yourself.`,
    grace: (date: string) =>
      `Your assistants answer on our AI keys for now. From ${date}, add your own Anthropic key to keep AI replies going.`,
    failing: (names: string) =>
      `Your ${names} key stopped working, so that AI is paused. Replace it to turn it back on.`,
    cta: "Add your AI key",
    ctaFailing: "Fix your AI key",
  },
  es: {
    warn: (pct: number, cap: string) =>
      `Has usado el ${pct}% del presupuesto gratuito de IA de ${cap} de este mes. Al agotarse, las respuestas con IA se pausan hasta el día 1 salvo que añadas tu propia clave de Anthropic.`,
    reached: (cap: string, date: string) =>
      `Has agotado el presupuesto gratuito mensual de IA de ${cap}. Las respuestas con IA están en pausa hasta el ${date}; añade tu propia clave de Anthropic para mantenerlas o responde tú a tus clientes.`,
    grace: (date: string) =>
      `Tus asistentes responden por ahora con nuestras claves de IA. A partir del ${date}, añade tu propia clave de Anthropic para mantener las respuestas con IA.`,
    failing: (names: string) =>
      `Tu clave de ${names} ha dejado de funcionar y esa IA está en pausa. Sustitúyela para reactivarla.`,
    cta: "Añadir tu clave de IA",
    ctaFailing: "Arreglar tu clave de IA",
  },
  va: {
    warn: (pct: number, cap: string) =>
      `Has usat el ${pct}% del pressupost gratuït d'IA de ${cap} d'este mes. Quan s'esgote, les respostes amb IA es pausen fins al dia 1 si no afegixes la teua pròpia clau d'Anthropic.`,
    reached: (cap: string, date: string) =>
      `Has esgotat el pressupost gratuït mensual d'IA de ${cap}. Les respostes amb IA estan en pausa fins al ${date}; afig la teua pròpia clau d'Anthropic per a mantindre-les o respon tu als teus clients.`,
    grace: (date: string) =>
      `Els teus assistents responen per ara amb les nostres claus d'IA. A partir del ${date}, afig la teua pròpia clau d'Anthropic per a mantindre les respostes amb IA.`,
    failing: (names: string) =>
      `La teua clau de ${names} ha deixat de funcionar i eixa IA està en pausa. Substitueix-la per a reactivar-la.`,
    cta: "Afegir la teua clau d'IA",
    ctaFailing: "Arreglar la teua clau d'IA",
  },
};

const LOCALE = { es: "es-ES", en: "en-US", va: "ca-ES-valencia" };

export function formatUsd(micros: number, locale: string) {
  return new Intl.NumberFormat(locale, { style: "currency", currency: "USD" }).format(
    micros / 1_000_000,
  );
}

export function formatResetDate(resetsAt: string, locale: string) {
  return new Intl.DateTimeFormat(locale, {
    day: "numeric",
    month: "long",
    timeZone: "Europe/Madrid",
  }).format(new Date(resetsAt));
}

const PROVIDER_NAMES: Record<string, string> = {
  ANTHROPIC: "Anthropic",
  OPENAI: "OpenAI",
  GEMINI: "Gemini",
};

/** Dashboard-wide notice about the account's AI keys and allowance. In order of priority: a key
 *  the provider refused, the notice period of an account that was uncapped before own keys, and
 *  the platform allowance running out. Renders nothing with a working Anthropic key, for a
 *  sponsored account, below the threshold, or when billing cannot be read. */
export default function SpendCapBanner() {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const locale = pick(LOCALE, lang);
  const [spend, setSpend] = useState<SpendBudget | null>(null);

  useEffect(() => {
    const load = () =>
      fetch("/api/account/billing")
        .then((r) => (r.ok ? r.json() : null))
        .then((data) => {
          if (data?.spend && typeof data.spend.spentMicros === "number") setSpend(data.spend);
        })
        .catch(() => {});
    load();
    // The AI keys card saves or removes a key on the same page: re-read so this notice follows.
    window.addEventListener(AI_KEYS_CHANGED, load);
    return () => window.removeEventListener(AI_KEYS_CHANGED, load);
  }, []);

  if (!spend) return null;

  const failing = spend.failingKeys ?? [];
  const hasAnthropic = (spend.ownKeys ?? []).includes("ANTHROPIC");
  // The backend returns graceUntil only while the notice period is running.
  const inGrace = spend.graceUntil != null;

  let text: string | null = null;
  let tone = "amber";
  let cta = c.cta;
  if (failing.length > 0) {
    text = c.failing(failing.map((p) => PROVIDER_NAMES[p] ?? p).join(", "));
    cta = c.ctaFailing;
  } else if (hasAnthropic) {
    return null;
  } else if (inGrace) {
    text = c.grace(formatResetDate(spend.graceUntil as string, locale));
  } else if (spend.capMicros != null && spend.percentUsed >= WARN_PERCENT) {
    const cap = formatUsd(spend.capMicros, locale);
    if (spend.reached) {
      text = c.reached(cap, formatResetDate(spend.resetsAt, locale));
      tone = "red";
    } else {
      text = c.warn(Math.min(spend.percentUsed, 99), cap);
    }
  }
  if (!text) return null;

  const toneClass =
    tone === "red"
      ? "border-red-200 dark:border-red-900 bg-red-50 dark:bg-red-950/40 text-red-800 dark:text-red-200"
      : "border-amber-200 dark:border-amber-800 bg-amber-50 dark:bg-amber-900/20 text-amber-800 dark:text-amber-200";

  return (
    <div
      role="status"
      className={`mb-6 rounded-xl border text-sm px-4 py-3 flex flex-col sm:flex-row sm:items-center gap-2 sm:gap-4 ${toneClass}`}
    >
      <p className="flex-1">{text}</p>
      <Link
        href="/dashboard/billing#ai-keys"
        className="inline-flex min-h-[44px] items-center font-medium underline underline-offset-2 whitespace-nowrap focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] rounded"
      >
        {cta}
      </Link>
    </div>
  );
}
