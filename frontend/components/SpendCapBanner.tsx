"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import { spendBanner } from "@/lib/spend-banner";

/** This month's AI spend against the account's allowance (spec ai-allowance), micro-USD.
 *  `capMicros` is null for an account with no allowance: sponsored, or on an instance with no
 *  limit. Shared with the billing page. */
export interface SpendBudget {
  spentMicros: number;
  capMicros: number | null;
  percentUsed: number;
  reached: boolean;
  resetsAt: string;
  /** What the instance's keys spent. */
  platformSpentMicros?: number;
}

const COPY = {
  en: {
    warn: (pct: number, cap: string) =>
      `You've used ${pct}% of this month's ${cap} AI allowance. When it runs out, AI replies pause until it resets.`,
    reached: (cap: string, date: string, canUpgrade: boolean) =>
      canUpgrade
        ? `Your monthly ${cap} AI allowance is used up. AI replies are paused until ${date}; upgrade your plan for a bigger allowance, or answer customers yourself.`
        : `Your monthly ${cap} AI allowance is used up. AI replies are paused until it resets on ${date}; you can answer customers yourself meanwhile.`,
    ctaUpgrade: "Upgrade your plan",
    ctaView: "View your plan",
  },
  es: {
    warn: (pct: number, cap: string) =>
      `Has usado el ${pct}% del presupuesto de IA de ${cap} de este mes. Al agotarse, las respuestas con IA se pausan hasta que se renueve.`,
    reached: (cap: string, date: string, canUpgrade: boolean) =>
      canUpgrade
        ? `Has agotado el presupuesto mensual de IA de ${cap}. Las respuestas con IA están en pausa hasta el ${date}; mejora tu plan para tener más presupuesto o responde tú a tus clientes.`
        : `Has agotado el presupuesto mensual de IA de ${cap}. Las respuestas con IA están en pausa hasta que se renueve el ${date}; mientras tanto puedes responder tú a tus clientes.`,
    ctaUpgrade: "Mejorar tu plan",
    ctaView: "Ver tu plan",
  },
  va: {
    warn: (pct: number, cap: string) =>
      `Has usat el ${pct}% del pressupost d'IA de ${cap} d'este mes. Quan s'esgote, les respostes amb IA es pausen fins que es renove.`,
    reached: (cap: string, date: string, canUpgrade: boolean) =>
      canUpgrade
        ? `Has esgotat el pressupost mensual d'IA de ${cap}. Les respostes amb IA estan en pausa fins al ${date}; millora el teu pla per a tindre més pressupost o respon tu als teus clients.`
        : `Has esgotat el pressupost mensual d'IA de ${cap}. Les respostes amb IA estan en pausa fins que es renove el ${date}; mentrestant pots respondre tu als teus clients.`,
    ctaUpgrade: "Millorar el teu pla",
    ctaView: "Veure el teu pla",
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

/** Dashboard-wide notice that the account's monthly AI allowance is nearly or fully used, linking
 *  to the billing page. Renders nothing for an account with no allowance, below the threshold, or
 *  when billing cannot be read. */
export default function SpendCapBanner() {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const locale = pick(LOCALE, lang);
  const [spend, setSpend] = useState<SpendBudget | null>(null);
  const [plan, setPlan] = useState<string | undefined>();
  const [checkoutPlans, setCheckoutPlans] = useState<string[] | undefined>();

  useEffect(() => {
    fetch("/api/account/billing")
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (data?.spend && typeof data.spend.spentMicros === "number") {
          setSpend(data.spend);
          setPlan(typeof data.plan === "string" ? data.plan : undefined);
          setCheckoutPlans(Array.isArray(data.checkoutPlans) ? data.checkoutPlans : undefined);
        }
      })
      .catch(() => {});
  }, []);

  const banner = spend ? spendBanner(spend, plan, checkoutPlans) : null;
  if (!spend || !banner || spend.capMicros == null) return null;

  const cap = formatUsd(spend.capMicros, locale);
  const text =
    banner.kind === "reached"
      ? c.reached(cap, formatResetDate(spend.resetsAt, locale), banner.canUpgrade)
      : c.warn(Math.min(spend.percentUsed, 99), cap);
  const toneClass =
    banner.kind === "reached"
      ? "border-red-200 dark:border-red-900 bg-red-50 dark:bg-red-950/40 text-red-800 dark:text-red-200"
      : "border-amber-200 dark:border-amber-800 bg-amber-50 dark:bg-amber-900/20 text-amber-800 dark:text-amber-200";

  return (
    <div
      role="status"
      className={`mb-6 rounded-xl border text-sm px-4 py-3 flex flex-col sm:flex-row sm:items-center gap-2 sm:gap-4 ${toneClass}`}
    >
      <p className="flex-1">{text}</p>
      <Link
        href="/dashboard/billing"
        className="inline-flex min-h-[44px] items-center font-medium underline underline-offset-2 whitespace-nowrap focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] rounded"
      >
        {banner.canUpgrade ? c.ctaUpgrade : c.ctaView}
      </Link>
    </div>
  );
}
