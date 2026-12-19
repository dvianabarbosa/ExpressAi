"use client";

import { useEffect, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import { formatResetDate, formatUsd, type SpendBudget } from "@/components/SpendCapBanner";

interface Billing {
  plan: string;
  period: string;
  monthlyUsed: number;
  monthlyLimit: number;
  botCount: number;
  maxBots: number;
  features: string[];
  spend?: SpendBudget | null;
  checkoutPlans?: string[];
}

const COPY = {
  en: {
    title: "Plan & usage",
    currentPlan: "Current plan",
    messagesThisMonth: "Messages this month",
    bots: "Bots",
    unlimited: "Unlimited",
    of: "of",
    resetsNote: "Resets at the start of next month.",
    aiBudget: "AI budget this month",
    whatsappTitle: "WhatsApp messages",
    whatsappNote: "Meta bills WhatsApp message charges (template messages such as reminders and announcements sent outside the 24-hour window) directly to your WhatsApp Business account, not through ExpressAi. Add a payment method in WhatsApp Manager so those messages can go out. Replies within 24 hours of a customer's message are free.",
    aiBudgetNote: "What your bot's AI replies, voice and Instagram Lab cost us. Your plan includes this much each month.",
    aiPaused: (date: string) => `The monthly AI allowance is used up, so AI replies are paused until ${date}. Commands, catalog and checkout keep working.`,
    aiPausedUpgrade: (date: string) => `The monthly AI allowance is used up, so AI replies are paused until ${date}, or until you upgrade your plan. Commands, catalog and checkout keep working.`,
    includes: "Your plan includes",
    coreIncluded: "AI replies, FAQs & business hours",
    chooseBasic: "Upgrade to Básico — €29/mo",
    choosePro: "Upgrade to Pro — €79/mo",
    manageBilling: "Manage billing",
    busy: "Redirecting…",
    upgradeNote: "Secure card payment, powered by Stripe. Cancel anytime.",
    loading: "Loading…",
    bannerSuccess: "🎉 Payment received — your plan will update in a moment.",
    bannerCancel: "Checkout canceled — no charge was made.",
    featureLabels: {
      APPOINTMENTS: "Appointment booking",
      ORDERS_PAYMENTS: "Orders & payments",
      REMINDERS: "Proactive reminders",
      SURVEYS: "Surveys",
    } as Record<string, string>,
  },
  es: {
    title: "Plan y uso",
    currentPlan: "Plan actual",
    messagesThisMonth: "Mensajes este mes",
    bots: "Bots",
    unlimited: "Ilimitado",
    of: "de",
    resetsNote: "Se renueva al inicio del mes que viene.",
    aiBudget: "Presupuesto de IA este mes",
    whatsappTitle: "Mensajes de WhatsApp",
    whatsappNote: "Meta cobra los mensajes de WhatsApp (los mensajes de plantilla, como recordatorios y anuncios enviados fuera de la ventana de 24 horas) directamente a tu cuenta de WhatsApp Business, no a través de ExpressAi. Añade un método de pago en WhatsApp Manager para que esos mensajes puedan enviarse. Las respuestas dentro de las 24 horas siguientes al mensaje de un cliente son gratis.",
    aiBudgetNote: "Lo que nos cuestan las respuestas con IA, las llamadas y el Instagram Lab de tu bot. Tu plan incluye esta cantidad cada mes.",
    aiPaused: (date: string) => `Se ha agotado el presupuesto mensual de IA, así que las respuestas con IA están en pausa hasta el ${date}. Los comandos, el catálogo y el pago siguen funcionando.`,
    aiPausedUpgrade: (date: string) => `Se ha agotado el presupuesto mensual de IA, así que las respuestas con IA están en pausa hasta el ${date} o hasta que mejores tu plan. Los comandos, el catálogo y el pago siguen funcionando.`,
    includes: "Tu plan incluye",
    coreIncluded: "Respuestas IA, FAQs y horario de atención",
    chooseBasic: "Mejorar a Básico — 29 €/mes",
    choosePro: "Mejorar a Pro — 79 €/mes",
    manageBilling: "Gestionar facturación",
    busy: "Redirigiendo…",
    upgradeNote: "Pago seguro con tarjeta, con tecnología de Stripe. Cancela cuando quieras.",
    loading: "Cargando…",
    bannerSuccess: "🎉 Pago recibido — tu plan se actualizará en un momento.",
    bannerCancel: "Pago cancelado — no se ha realizado ningún cargo.",
    featureLabels: {
      APPOINTMENTS: "Agenda de citas",
      ORDERS_PAYMENTS: "Pedidos y pagos",
      REMINDERS: "Recordatorios proactivos",
      SURVEYS: "Encuestas",
    } as Record<string, string>,
  },
  va: {
    title: "Pla i ús",
    currentPlan: "Pla actual",
    messagesThisMonth: "Missatges d'este mes",
    bots: "Bots",
    unlimited: "Il·limitat",
    of: "de",
    resetsNote: "Es renova al principi del mes que ve.",
    aiBudget: "Pressupost d'IA este mes",
    whatsappTitle: "Missatges de WhatsApp",
    whatsappNote: "Meta cobra els missatges de WhatsApp (els missatges de plantilla, com ara recordatoris i anuncis enviats fora de la finestra de 24 hores) directament al teu compte de WhatsApp Business, no a través d'ExpressAi. Afig un mètode de pagament en WhatsApp Manager perquè eixos missatges es puguen enviar. Les respostes dins de les 24 hores següents al missatge d'un client són gratis.",
    aiBudgetNote: "El que ens costen les respostes amb IA, les cridades i l'Instagram Lab del teu bot. El teu pla inclou esta quantitat cada mes.",
    aiPaused: (date: string) => `S'ha esgotat el pressupost mensual d'IA, així que les respostes amb IA estan en pausa fins al ${date}. Els comandaments, el catàleg i el pagament continuen funcionant.`,
    aiPausedUpgrade: (date: string) => `S'ha esgotat el pressupost mensual d'IA, així que les respostes amb IA estan en pausa fins al ${date} o fins que milloris el teu pla. Els comandaments, el catàleg i el pagament continuen funcionant.`,
    includes: "El teu pla inclou",
    coreIncluded: "Respostes IA, FAQs i horari d'atenció",
    chooseBasic: "Millorar a Básico — 29 €/mes",
    choosePro: "Millorar a Pro — 79 €/mes",
    manageBilling: "Gestionar la facturació",
    busy: "Redirigint…",
    upgradeNote: "Pagament segur amb targeta, amb tecnologia de Stripe. Cancel·la quan vullgues.",
    loading: "Carregant…",
    bannerSuccess: "🎉 Pagament rebut — el teu pla s'actualitzarà en un moment.",
    bannerCancel: "Pagament cancel·lat — no s'ha fet cap càrrec.",
    featureLabels: {
      APPOINTMENTS: "Agenda de cites",
      ORDERS_PAYMENTS: "Comandes i pagaments",
      REMINDERS: "Recordatoris proactius",
      SURVEYS: "Enquestes",
    } as Record<string, string>,
  },
};

const PLAN_LABELS: Record<string, string> = {
  FREE: "Gratis",
  BASIC: "Básico",
  PRO: "Pro",
  BUSINESS: "Business",
};

const RANK: Record<string, number> = { FREE: 0, BASIC: 1, PRO: 2, BUSINESS: 3 };

// BCP-47 tag used to format the usage numbers, per UI language. `ca-ES-valencia` is the same tag
// the sitemap and the <html lang> script use; Intl resolves it to `ca-ES`, which groups and
// separates exactly like `es-ES`.
const NUMBER_LOCALE = { es: "es-ES", en: "en-US", va: "ca-ES-valencia" };

export default function BillingPage() {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const [billing, setBilling] = useState<Billing | null>(null);
  const [busy, setBusy] = useState(false);
  const [banner, setBanner] = useState<"success" | "cancel" | null>(null);

  function load() {
    fetch("/api/account/billing")
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (data && typeof data.plan === "string") {
          setBilling(data);
          const params = new URLSearchParams(window.location.search);
          const targetPlan = (params.get("plan") ?? params.get("upgrade"))?.toUpperCase();
          if (
            (targetPlan === "BASIC" || targetPlan === "PRO") &&
            Array.isArray(data.checkoutPlans) &&
            data.checkoutPlans.includes(targetPlan)
          ) {
            post("/api/account/billing/checkout", { plan: targetPlan });
          }
        }
      })
      .catch(() => {});
  }

  async function post(path: string, body?: object) {
    setBusy(true);
    try {
      const res = await fetch(path, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: body ? JSON.stringify(body) : undefined,
      });
      const data = await res.json().catch(() => null);
      if (res.ok && data?.url) {
        window.location.href = data.url;
        return;
      }
    } catch {
      // fall through to re-enable the buttons
    }
    setBusy(false);
  }

  useEffect(() => {
    load();
    const params = new URLSearchParams(window.location.search);
    const up = params.get("upgrade");
    if (up === "success" || up === "cancel") {
      setBanner(up);
      if (up === "success") {
        // The webhook updates the plan a moment after redirect — refetch shortly after.
        setTimeout(load, 3500);
      }
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const fmt = (n: number) => n.toLocaleString(pick(NUMBER_LOCALE, lang));
  const limitLabel = (limit: number) => (limit < 0 ? c.unlimited : fmt(limit));
  const pct =
    billing && billing.monthlyLimit > 0
      ? Math.min(100, Math.round((billing.monthlyUsed / billing.monthlyLimit) * 100))
      : 0;
  const over =
    !!billing && billing.monthlyLimit >= 0 && billing.monthlyUsed >= billing.monthlyLimit;
  const rank = billing ? RANK[billing.plan] ?? 0 : 0;
  const spend = billing?.spend?.capMicros != null ? billing.spend : null;
  const locale = pick(NUMBER_LOCALE, lang);
  const checkoutPlans = billing?.checkoutPlans ?? [];
  const showBasic = rank < 1 && checkoutPlans.includes("BASIC");
  const showPro = rank < 2 && checkoutPlans.includes("PRO");
  // The Stripe portal only exists when billing is configured; checkoutPlans is empty without it,
  // so an operator default of BASIC/PRO on a billing-less instance gets no dead button.
  const showPortal = (rank === 1 || rank === 2) && checkoutPlans.length > 0;
  const anyUpgradeOffered = showBasic || showPro;

  const secondaryBtn =
    "border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 text-sm font-medium px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50";
  const primaryBtn =
    "bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950 disabled:opacity-50";

  return (
    <div className="max-w-3xl">
      <h1 className="text-xl md:text-2xl font-bold mb-6">{c.title}</h1>

      {banner === "success" && (
        <div className="mb-6 rounded-xl border border-green-200 dark:border-green-800 bg-green-50 dark:bg-green-900/30 text-green-800 dark:text-green-200 text-sm px-4 py-3">
          {c.bannerSuccess}
        </div>
      )}
      {banner === "cancel" && (
        <div className="mb-6 rounded-xl border border-amber-200 dark:border-amber-800 bg-amber-50 dark:bg-amber-900/20 text-amber-800 dark:text-amber-200 text-sm px-4 py-3">
          {c.bannerCancel}
        </div>
      )}

      {!billing ? (
        <p className="text-zinc-500 dark:text-zinc-400">{c.loading}</p>
      ) : (
        <div className="space-y-6">
          <div className="bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
            <p className="text-sm text-zinc-500 dark:text-zinc-400">{c.currentPlan}</p>
            <p className="text-2xl font-bold mt-1">
              {PLAN_LABELS[billing.plan] ?? billing.plan}
            </p>

            <div className="mt-6 mb-5">
              <div className="flex items-baseline justify-between text-sm mb-2">
                <span className="font-medium text-zinc-700 dark:text-zinc-200">{c.messagesThisMonth}</span>
                <span className="text-zinc-500 dark:text-zinc-400">
                  {fmt(billing.monthlyUsed)} {c.of} {limitLabel(billing.monthlyLimit)}
                </span>
              </div>
              {billing.monthlyLimit >= 0 && (
                <div className="h-2.5 w-full rounded-full bg-zinc-100 dark:bg-zinc-800 overflow-hidden">
                  <div
                    className={`h-full rounded-full transition-all ${
                      over ? "bg-red-500" : "bg-[#25D366]"
                    }`}
                    style={{ width: `${pct}%` }}
                  />
                </div>
              )}
              <p className="text-xs text-zinc-400 dark:text-zinc-500 mt-2">{c.resetsNote}</p>
            </div>

            {spend && (
              <div className="mb-5">
                <div className="flex items-baseline justify-between text-sm mb-2">
                  <span className="font-medium text-zinc-700 dark:text-zinc-200">{c.aiBudget}</span>
                  <span className="text-zinc-500 dark:text-zinc-400">
                    {formatUsd(spend.platformSpentMicros ?? spend.spentMicros, locale)} {c.of}{" "}
                    {formatUsd(spend.capMicros ?? 0, locale)}
                  </span>
                </div>
                <div
                  className="h-2.5 w-full rounded-full bg-zinc-100 dark:bg-zinc-800 overflow-hidden"
                  role="progressbar"
                  aria-label={c.aiBudget}
                  aria-valuemin={0}
                  aria-valuemax={100}
                  aria-valuenow={Math.min(100, spend.percentUsed)}
                >
                  <div
                    className={`h-full rounded-full transition-all ${
                      spend.reached
                        ? "bg-red-500"
                        : spend.percentUsed >= 80
                          ? "bg-amber-500"
                          : "bg-[#25D366]"
                    }`}
                    style={{ width: `${Math.min(100, spend.percentUsed)}%` }}
                  />
                </div>
                <p className="text-xs text-zinc-400 dark:text-zinc-500 mt-2">
                  {spend.reached
                    ? (anyUpgradeOffered ? c.aiPausedUpgrade : c.aiPaused)(
                        formatResetDate(spend.resetsAt, locale),
                      )
                    : c.aiBudgetNote}
                </p>
              </div>
            )}

            <div className="flex items-baseline justify-between text-sm">
              <span className="font-medium text-zinc-700 dark:text-zinc-200">{c.bots}</span>
              <span className="text-zinc-500 dark:text-zinc-400">
                {fmt(billing.botCount)} {c.of} {limitLabel(billing.maxBots)}
              </span>
            </div>

            {(anyUpgradeOffered || showPortal) && (
              <div className="mt-6 flex flex-wrap gap-3">
                {showBasic && (
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => post("/api/account/billing/checkout", { plan: "BASIC" })}
                    className={secondaryBtn}
                  >
                    {busy ? c.busy : c.chooseBasic}
                  </button>
                )}
                {showPro && (
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => post("/api/account/billing/checkout", { plan: "PRO" })}
                    className={primaryBtn}
                  >
                    {busy ? c.busy : c.choosePro}
                  </button>
                )}
                {showPortal && (
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => post("/api/account/billing/portal")}
                    className={secondaryBtn}
                  >
                    {busy ? c.busy : c.manageBilling}
                  </button>
                )}
              </div>
            )}
          </div>

          <div className="bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
            <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200 mb-4">{c.includes}</p>
            <ul className="space-y-2.5">
              <FeatureRow label={c.coreIncluded} />
              {billing.features.map((f) => (
                <FeatureRow key={f} label={c.featureLabels[f] ?? f} />
              ))}
            </ul>
          </div>

          <div className="bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
            <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200 mb-2">{c.whatsappTitle}</p>
            <p className="text-sm text-zinc-500 dark:text-zinc-400">{c.whatsappNote}</p>
          </div>

          {anyUpgradeOffered && (
            <p className="text-sm text-zinc-500 dark:text-zinc-400">{c.upgradeNote}</p>
          )}
        </div>
      )}
    </div>
  );
}

function FeatureRow({ label }: { label: string }) {
  return (
    <li className="flex items-center gap-2 text-sm text-zinc-600 dark:text-zinc-300">
      <svg
        viewBox="0 0 24 24"
        className="w-4 h-4 text-green-700 dark:text-[#25D366] flex-shrink-0"
        fill="currentColor"
        aria-hidden="true"
      >
        <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 15l-5-5 1.41-1.41L10 14.17l7.59-7.59L19 8l-9 9z" />
      </svg>
      {label}
    </li>
  );
}
