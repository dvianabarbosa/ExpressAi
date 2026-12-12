"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useLanguage, pick } from "@/lib/language-context";

interface LinkStatus {
  linked: boolean;
  maskedPhone: string | null;
  verifiedAt: string | null;
}

const COPY = {
  en: {
    title: "WhatsApp admin access",
    explainer:
      "Link a personal WhatsApp number to manage THIS bot from chat: metrics, automations and configuration. Each bot is linked separately.",
    linkedAs: "Linked number",
    unlink: "Unlink number",
    unlinkNote: "The number will be treated as a regular customer of this bot again.",
    resetContext: "Reset chat memory",
    resetContextNote:
      "The agent forgets the admin chat so far and starts fresh. Messages stay in WhatsApp. You can also text /reset to the bot.",
    resetContextConfirm: "Reset the admin agent's memory for this bot?",
    resetContextDone: "Memory reset. The next message starts a fresh conversation.",
    loading: "Loading…",
    error: "Something went wrong. Try again.",
    frozen:
      "Your assistant now has its own chat here in the dashboard, with no phone to link. New WhatsApp admin numbers are no longer added.",
    ask: "Ask about your business",
  },
  es: {
    title: "Acceso admin por WhatsApp",
    explainer:
      "Vincula un número personal de WhatsApp para gestionar ESTE bot desde el chat: métricas, automatizaciones y configuración. Cada bot se vincula por separado.",
    linkedAs: "Número vinculado",
    unlink: "Desvincular número",
    unlinkNote: "El número volverá a tratarse como un cliente normal de este bot.",
    resetContext: "Borrar memoria del chat",
    resetContextNote:
      "El agente olvida el chat de administración hasta ahora y empieza de cero. Los mensajes siguen en WhatsApp. También puedes escribir /reset al bot.",
    resetContextConfirm: "¿Borrar la memoria del agente admin de este bot?",
    resetContextDone: "Memoria borrada. El siguiente mensaje empieza una conversación nueva.",
    loading: "Cargando…",
    error: "Algo ha fallado. Inténtalo de nuevo.",
    frozen:
      "Tu asistente tiene ahora su propio chat aquí en el panel, sin vincular ningún teléfono. Ya no se añaden números de administración por WhatsApp.",
    ask: "Pregunta por tu negocio",
  },
  va: {
    title: "Accés admin per WhatsApp",
    explainer:
      "Vincula un número personal de WhatsApp per a gestionar ESTE bot des del xat: mètriques, automatitzacions i configuració. Cada bot es vincula per separat.",
    linkedAs: "Número vinculat",
    unlink: "Desvincular número",
    unlinkNote: "El número tornarà a tractar-se com un client normal d'este bot.",
    resetContext: "Esborrar memòria del xat",
    resetContextNote:
      "L'agent oblida el xat d'administració fins ara i comença de zero. Els missatges continuen en WhatsApp. També pots escriure /reset al bot.",
    resetContextConfirm: "Esborrar la memòria de l'agent admin d'este bot?",
    resetContextDone: "Memòria esborrada. El següent missatge comença una conversa nova.",
    loading: "Carregant…",
    error: "Alguna cosa ha fallat. Torna-ho a intentar.",
    frozen:
      "El teu assistent té ara el seu propi xat ací al panell, sense vincular cap telèfon. Ja no s'afigen números d'administració per WhatsApp.",
    ask: "Pregunta pel teu negoci",
  },
};

/** Per-bot WhatsApp admin access. Frozen since the assistant got its own dashboard chat: an
 *  existing link keeps working and can be reset or removed, and no new one is offered. */
export default function AdminAccessCard({ botId }: { botId: string }) {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const [status, setStatus] = useState<LinkStatus | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    fetch(`/api/bots/${botId}/owner-link`)
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then(setStatus)
      .catch(() => setError(true));
  }, [botId]);

  useEffect(() => {
    load();
  }, [load]);

  async function unlink() {
    setBusy(true);
    setError(false);
    try {
      const res = await fetch(`/api/bots/${botId}/owner-link`, { method: "DELETE" });
      if (!res.ok) throw new Error();
      load();
    } catch {
      setError(true);
    } finally {
      setBusy(false);
    }
  }

  // Makes the admin agent forget the owner thread: from here on it answers as if the chat had
  // just started. The bubbles stay in WhatsApp — only the model's view of them is cleared.
  async function resetContext() {
    if (busy) return;
    if (!window.confirm(c.resetContextConfirm)) return;
    setBusy(true);
    setError(false);
    setNotice(null);
    try {
      const res = await fetch(`/api/bots/${botId}/owner-link/reset-context`, {
        method: "POST",
      });
      if (!res.ok) throw new Error();
      setNotice(c.resetContextDone);
    } catch {
      setError(true);
    } finally {
      setBusy(false);
    }
  }

  const secondaryBtn =
    "border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 text-sm font-medium px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50";

  return (
    <div className="mt-6 bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
      <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">{c.title}</p>
      {status?.linked && (
        <p className="mt-2 text-sm text-zinc-500 dark:text-zinc-400">{c.explainer}</p>
      )}

      {error && <p className="mt-4 text-sm text-red-600 dark:text-red-400">{c.error}</p>}

      {!status && !error && (
        <p className="mt-4 text-sm text-zinc-500 dark:text-zinc-400">{c.loading}</p>
      )}

      {status?.linked && (
        <div className="mt-4 space-y-3">
          <p className="text-sm text-zinc-700 dark:text-zinc-200">
            {c.linkedAs}: <span className="font-mono">{status.maskedPhone}</span>
          </p>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={resetContext}
              disabled={busy}
              className={secondaryBtn}
            >
              {c.resetContext}
            </button>
            <button type="button" onClick={unlink} disabled={busy} className={secondaryBtn}>
              {c.unlink}
            </button>
          </div>
          {notice && (
            <p className="text-sm text-green-700 dark:text-green-300" role="status">
              {notice}
            </p>
          )}
          <p className="text-xs text-zinc-400 dark:text-zinc-500">{c.resetContextNote}</p>
          <p className="text-xs text-zinc-400 dark:text-zinc-500">{c.unlinkNote}</p>
        </div>
      )}

      {status && !status.linked && (
        <div className="mt-2">
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{c.frozen}</p>
          <Link
            href={`/bots/${botId}?chat=owner`}
            className="mt-3 inline-block rounded text-sm font-medium text-green-700 hover:underline dark:text-[#25D366] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
          >
            {c.ask}
          </Link>
        </div>
      )}
    </div>
  );
}
