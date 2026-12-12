"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";

type Prefs = {
  necessary: true;
  analytics: boolean;
  marketing: boolean;
};

const STORAGE_KEY = "cookie-consent-v1";

const t = {
  en: {
    title: "We value your privacy",
    body: "We use cookies to enhance your browsing experience, serve personalised content, and analyse our traffic. By clicking “Accept All”, you consent to our use of cookies.",
    policyLink: "Read our Privacy Policy",
    termsLink: "Terms of Service",
    customize: "Customize preferences",
    save: "Save preferences",
    reject: "Reject All",
    accept: "Accept All",
    catNecessary: "Strictly necessary",
    catNecessaryDesc: "Required for the site to function. Always on.",
    catAnalytics: "Analytics",
    catAnalyticsDesc: "Help us understand how visitors use the site.",
    catMarketing: "Marketing",
    catMarketingDesc: "Used to deliver personalised content or ads.",
    alwaysOn: "Always on",
  },
  es: {
    title: "Valoramos tu privacidad",
    body: "Utilizamos cookies para mejorar tu experiencia de navegación, ofrecer contenido personalizado y analizar nuestro tráfico. Al hacer clic en “Aceptar todo”, aceptas nuestro uso de cookies.",
    policyLink: "Lee nuestra Política de Privacidad",
    termsLink: "Términos del Servicio",
    customize: "Personalizar preferencias",
    save: "Guardar preferencias",
    reject: "Rechazar todo",
    accept: "Aceptar todo",
    catNecessary: "Estrictamente necesarias",
    catNecessaryDesc: "Necesarias para el funcionamiento del sitio. Siempre activas.",
    catAnalytics: "Analíticas",
    catAnalyticsDesc: "Nos ayudan a entender cómo se usa el sitio.",
    catMarketing: "Marketing",
    catMarketingDesc: "Usadas para mostrar contenido o anuncios personalizados.",
    alwaysOn: "Siempre activas",
  },
  va: {
    title: "Valorem la teua privacitat",
    body: "Utilitzem cookies per a millorar la teua experiència de navegació, oferir contingut personalitzat i analitzar el nostre trànsit. En fer clic a “Acceptar-ho tot”, acceptes el nostre ús de cookies.",
    policyLink: "Llig la nostra Política de Privacitat",
    termsLink: "Condicions del Servici",
    customize: "Personalitzar preferències",
    save: "Guardar preferències",
    reject: "Rebutjar-ho tot",
    accept: "Acceptar-ho tot",
    catNecessary: "Estrictament necessàries",
    catNecessaryDesc: "Necessàries per al funcionament del lloc web. Sempre actives.",
    catAnalytics: "Analítiques",
    catAnalyticsDesc: "Ens ajuden a entendre com s'usa el lloc web.",
    catMarketing: "Màrqueting",
    catMarketingDesc: "Utilitzades per a mostrar contingut o anuncis personalitzats.",
    alwaysOn: "Sempre actives",
  },
};

export default function CookieConsent() {
  // The provider owns both the language (clamped to what the surface speaks:
  // the HR landing declares ["en", "es"], so this banner is never Valencian
  // there) and the link policy (prefixes only where locale routes exist).
  const { lang, localeLink: href } = useLanguage();
  const s = pick(t, lang);
  const [visible, setVisible] = useState(false);
  const [showCustomize, setShowCustomize] = useState(false);
  const [prefs, setPrefs] = useState<Prefs>({
    necessary: true,
    analytics: false,
    marketing: false,
  });

  useEffect(() => {
    try {
      const stored = localStorage.getItem(STORAGE_KEY);
      // Read after mount: localStorage is not available during the server render.
      // eslint-disable-next-line react-hooks/set-state-in-effect
      if (!stored) setVisible(true);
    } catch {
      setVisible(true);
    }
  }, []);

  function persist(next: Prefs) {
    try {
      localStorage.setItem(
        STORAGE_KEY,
        JSON.stringify({ ...next, ts: Date.now() }),
      );
      // Let analytics/marketing integrations (e.g. GoogleAnalytics) react without a reload.
      window.dispatchEvent(
        new CustomEvent("cookie-consent-changed", { detail: next }),
      );
    } catch {}
    setVisible(false);
  }

  function acceptAll() {
    persist({ necessary: true, analytics: true, marketing: true });
  }

  function rejectAll() {
    persist({ necessary: true, analytics: false, marketing: false });
  }

  function saveCustom() {
    persist(prefs);
  }

  if (!visible) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="cookie-title"
      className="fixed inset-x-0 bottom-0 z-[60] px-4 pb-4 sm:px-6 sm:pb-6"
    >
      <div className="mx-auto max-w-3xl rounded-2xl bg-white shadow-2xl border border-zinc-200 overflow-hidden dark:bg-zinc-900 dark:border-zinc-700">
        <div className="p-5 sm:p-6">
          <h2
            id="cookie-title"
            className="text-base sm:text-lg font-semibold text-zinc-900 dark:text-zinc-100"
          >
            {s.title}
          </h2>
          <p className="mt-2 text-sm text-zinc-600 leading-relaxed dark:text-zinc-300">
            {s.body}{" "}
            <Link
              href={href("/privacy-policy")}
              className="text-[#25D366] underline underline-offset-2 hover:text-[#1ebe5d]"
            >
              {s.policyLink}
            </Link>{" "}
            &middot;{" "}
            <Link
              href={href("/terms-of-service")}
              className="text-[#25D366] underline underline-offset-2 hover:text-[#1ebe5d]"
            >
              {s.termsLink}
            </Link>
            .
          </p>

          {showCustomize && (
            <div className="mt-5 space-y-3 border-t border-zinc-100 pt-4 dark:border-zinc-800">
              <CategoryRow
                title={s.catNecessary}
                desc={s.catNecessaryDesc}
                checked
                disabled
                badge={s.alwaysOn}
              />
              <CategoryRow
                title={s.catAnalytics}
                desc={s.catAnalyticsDesc}
                checked={prefs.analytics}
                onChange={(v) => setPrefs((p) => ({ ...p, analytics: v }))}
              />
              <CategoryRow
                title={s.catMarketing}
                desc={s.catMarketingDesc}
                checked={prefs.marketing}
                onChange={(v) => setPrefs((p) => ({ ...p, marketing: v }))}
              />
            </div>
          )}

          <div className="mt-5 flex flex-col-reverse sm:flex-row sm:flex-wrap gap-2 sm:justify-end">
            {showCustomize ? (
              <button
                onClick={saveCustom}
                className="px-4 py-2 rounded-full text-sm font-medium border border-zinc-200 text-zinc-700 hover:bg-zinc-50 dark:border-zinc-700 dark:text-zinc-200 dark:hover:bg-zinc-800"
              >
                {s.save}
              </button>
            ) : (
              <button
                onClick={() => setShowCustomize(true)}
                className="px-4 py-2 rounded-full text-sm font-medium text-zinc-600 hover:text-zinc-900 dark:text-zinc-300 dark:hover:text-white"
              >
                {s.customize}
              </button>
            )}
            <button
              onClick={rejectAll}
              className="px-4 py-2 rounded-full text-sm font-medium border border-zinc-200 text-zinc-700 hover:bg-zinc-50"
            >
              {s.reject}
            </button>
            <button
              onClick={acceptAll}
              className="px-5 py-2 rounded-full text-sm font-semibold bg-[#25D366] text-white hover:bg-[#1ebe5d] shadow-sm"
            >
              {s.accept}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}

function CategoryRow({
  title,
  desc,
  checked,
  onChange,
  disabled,
  badge,
}: {
  title: string;
  desc: string;
  checked: boolean;
  onChange?: (v: boolean) => void;
  disabled?: boolean;
  badge?: string;
}) {
  return (
    <div className="flex items-start justify-between gap-4">
      <div>
        <p className="text-sm font-medium text-zinc-800 dark:text-zinc-100">{title}</p>
        <p className="text-xs text-zinc-500 mt-0.5 dark:text-zinc-400">{desc}</p>
      </div>
      {disabled ? (
        <span className="text-[10px] uppercase tracking-wide font-semibold text-zinc-400 mt-1 whitespace-nowrap">
          {badge}
        </span>
      ) : (
        <label className="relative inline-flex items-center cursor-pointer mt-1">
          <input
            type="checkbox"
            className="sr-only peer"
            checked={checked}
            onChange={(e) => onChange?.(e.target.checked)}
          />
          <span className="w-10 h-6 bg-zinc-200 rounded-full peer-checked:bg-[#25D366] transition-colors dark:bg-zinc-700" />
          <span className="absolute left-0.5 top-0.5 w-5 h-5 bg-white rounded-full transition-transform peer-checked:translate-x-4 shadow" />
        </label>
      )}
    </div>
  );
}
