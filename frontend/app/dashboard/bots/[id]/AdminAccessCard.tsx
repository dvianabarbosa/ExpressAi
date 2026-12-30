"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useLanguage, pick } from "@/lib/language-context";
import { useSharedManager } from "@/lib/instance-features";
import ManagerAccessCard from "@/app/dashboard/ManagerAccessCard";

interface LinkStatus {
  linked: boolean;
  maskedPhone: string | null;
  verifiedAt: string | null;
  whatsappConnected: boolean;
  relayOnly: boolean;
  confirmationEmailAvailable: boolean;
}

interface LinkCode {
  code: string;
  expiresAt: string;
}

/** While a code is out, the card watches for the owner accepting the email in another tab. */
const LINK_POLL_MS = 5_000;
/** The emailed link outlives the code by at most this long. */
const CONFIRM_TTL_MS = 15 * 60_000;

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
    intro:
      "Manage this assistant by texting or sending voice notes from your own WhatsApp. It's the same manager as the chat in the dashboard.",
    differentNumber:
      "Use a different number from the assistant's. Anyone with that phone can read your customers' conversations.",
    noWhatsapp: "Connect WhatsApp to this assistant first. Then you can link your phone here.",
    relayOnly: "This assistant only forwards messages, so it can't be managed from WhatsApp.",
    noMail: "Linking is unavailable because this server can't send email yet. Its operator has to set that up.",
    start: "Link my phone",
    stepSend: "Send this code from your phone to the assistant",
    stepEmail: "Then open the email we send to the address you sign in with, and confirm.",
    openWhatsapp: "Send in WhatsApp",
    validUntil: "Valid until",
    codeExpired: "This code has expired. If you already sent it, check your email.",
    newCode: "Get a new code",
    ask: "Ask about your business",
    accountLinksNote: "New WhatsApp links are now made to your whole account.",
    accountLinkText: "Manage in Account",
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
    intro:
      "Gestiona este asistente escribiéndole o enviándole notas de voz desde tu propio WhatsApp. Es el mismo gestor que el chat del panel.",
    differentNumber:
      "Usa un número distinto al del asistente. Quien tenga ese teléfono podrá leer las conversaciones de tus clientes.",
    noWhatsapp: "Primero conecta WhatsApp a este asistente. Después podrás vincular tu teléfono aquí.",
    relayOnly: "Este asistente solo reenvía mensajes, así que no se puede gestionar desde WhatsApp.",
    noMail: "No se puede vincular porque este servidor aún no puede enviar emails. Debe configurarlo quien lo administra.",
    start: "Vincular mi teléfono",
    stepSend: "Envía este código desde tu teléfono al asistente",
    stepEmail: "Después abre el email que enviamos a la dirección con la que inicias sesión y confirma.",
    openWhatsapp: "Enviar por WhatsApp",
    validUntil: "Válido hasta las",
    codeExpired: "Este código ha caducado. Si ya lo enviaste, revisa tu email.",
    newCode: "Obtener otro código",
    ask: "Pregunta por tu negocio",
    accountLinksNote: "Las nuevas vinculaciones de WhatsApp ahora se hacen para toda la cuenta.",
    accountLinkText: "Gestionar en Cuenta",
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
    intro:
      "Gestiona este assistent escrivint-li o enviant-li notes de veu des del teu propi WhatsApp. És el mateix gestor que el xat del panell.",
    differentNumber:
      "Usa un número diferent del de l'assistent. Qui tinga eixe telèfon podrà llegir les converses dels teus clients.",
    noWhatsapp: "Primer connecta WhatsApp a este assistent. Després podràs vincular el teu telèfon ací.",
    relayOnly: "Este assistent només reenvia missatges, així que no es pot gestionar des de WhatsApp.",
    noMail: "No es pot vincular perquè este servidor encara no pot enviar emails. Ho ha de configurar qui l'administra.",
    start: "Vincular el meu telèfon",
    stepSend: "Envia este codi des del teu telèfon a l'assistent",
    stepEmail: "Després obri l'email que enviem a l'adreça amb què inicies sessió i confirma.",
    openWhatsapp: "Enviar per WhatsApp",
    validUntil: "Vàlid fins a les",
    codeExpired: "Este codi ha caducat. Si ja l'has enviat, revisa el teu email.",
    newCode: "Obtindre un altre codi",
    ask: "Pregunta pel teu negoci",
    accountLinksNote: "Les noves vinculacions de WhatsApp ara es fan per a tot el compte.",
    accountLinkText: "Gestionar en Compte",
  },
};

/** Per-bot WhatsApp admin access: link the owner's phone, or reset and remove an existing link. The
 *  code alone links nothing; the owner also accepts an email sent to their login address. */
export default function AdminAccessCard({
  botId,
  whatsappNumber,
}: {
  botId: string;
  whatsappNumber: string | null;
}) {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const { shared, loading: featuresLoading } = useSharedManager();
  const [status, setStatus] = useState<LinkStatus | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [code, setCode] = useState<LinkCode | null>(null);
  const [codeExpired, setCodeExpired] = useState(false);
  /** The account got a manager number after this page was opened, so the server refuses this card. */
  const [moved, setMoved] = useState(false);

  const load = useCallback(() => {
    fetch(`/api/bots/${botId}/owner-link`)
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then(setStatus)
      .catch(() => setError(true));
  }, [botId]);

  useEffect(() => {
    load();
  }, [load]);

  const linked = status?.linked ?? false;
  useEffect(() => {
    if (!code || linked) return;
    const expiresAt = new Date(code.expiresAt).getTime();
    const timer = setInterval(() => {
      const now = Date.now();
      setCodeExpired(now >= expiresAt);
      if (now >= expiresAt + CONFIRM_TTL_MS) {
        clearInterval(timer);
        return;
      }
      if (document.hidden) return;
      // A missed poll is not worth an error: the next one asks again.
      fetch(`/api/bots/${botId}/owner-link`)
        .then((r) => (r.ok ? r.json() : Promise.reject()))
        .then(setStatus)
        .catch(() => {});
    }, LINK_POLL_MS);
    return () => clearInterval(timer);
  }, [botId, code, linked]);

  async function requestCode() {
    if (busy) return;
    setBusy(true);
    setError(false);
    try {
      const res = await fetch(`/api/bots/${botId}/owner-link/code`, { method: "POST" });
      if (res.status === 409 && (await res.text()).includes("manager_available")) {
        setMoved(true);
        return;
      }
      if (!res.ok) throw new Error();
      setCode(await res.json());
      setCodeExpired(false);
    } catch {
      setError(true);
      load();
    } finally {
      setBusy(false);
    }
  }

  async function unlink() {
    setBusy(true);
    setError(false);
    try {
      const res = await fetch(`/api/bots/${botId}/owner-link`, { method: "DELETE" });
      if (!res.ok) throw new Error();
      setCode(null);
      setNotice(null);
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

  if (!error && (featuresLoading || !status)) {
    return (
      <div className="mt-6 bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
        <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">{c.title}</p>
        <p className="mt-4 text-sm text-zinc-500 dark:text-zinc-400" role="status">
          {c.loading}
        </p>
      </div>
    );
  }

  // Unknown, so neither way of linking can be offered. An existing link can still be managed.
  if (shared === null && !featuresLoading && !status?.linked) {
    return (
      <div className="mt-6 bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
        <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">{c.title}</p>
        <p className="mt-4 text-sm text-red-600 dark:text-red-400" role="alert">{c.error}</p>
      </div>
    );
  }

  if ((shared || moved) && status && !status.linked) {
    return (
      <div className="mt-6">
        <ManagerAccessCard />
      </div>
    );
  }

  const blocked = !status
    ? null
    : !status.whatsappConnected
      ? c.noWhatsapp
      : status.relayOnly
        ? c.relayOnly
        : !status.confirmationEmailAvailable
          ? c.noMail
          : null;
  const assistantDigits = whatsappNumber?.replace(/\D/g, "") ?? "";

  const primaryBtn =
    "inline-flex items-center justify-center min-h-[40px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50";
  const secondaryBtn =
    "inline-flex items-center justify-center min-h-[40px] border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 text-sm font-medium px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50";

  return (
    <div className="mt-6 bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
      <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">{c.title}</p>
      {status?.linked && (
        <p className="mt-2 text-sm text-zinc-500 dark:text-zinc-400">{c.explainer}</p>
      )}

      {error && <p className="mt-4 text-sm text-red-600 dark:text-red-400" role="alert">{c.error}</p>}

      {!status && !error && (
        <p className="mt-4 text-sm text-zinc-500 dark:text-zinc-400" role="status">{c.loading}</p>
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

          {shared && (
            <p className="pt-2 text-xs text-zinc-500 dark:text-zinc-400 border-t border-zinc-100 dark:border-zinc-800">
              {c.accountLinksNote}{" "}
              <Link
                href="/dashboard/account"
                className="text-green-700 hover:underline dark:text-[#25D366] font-medium"
              >
                {c.accountLinkText}
              </Link>
              .
            </p>
          )}
        </div>
      )}

      {status && !status.linked && (
        <div className="mt-2 space-y-4 text-sm text-zinc-500 dark:text-zinc-400">
          <p>{c.intro}</p>
          {blocked ? (
            <>
              <p className="text-zinc-700 dark:text-zinc-200">{blocked}</p>
              <Link
                href={`/bots/${botId}?chat=owner`}
                className="inline-block rounded font-medium text-green-700 hover:underline dark:text-[#25D366] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
              >
                {c.ask}
              </Link>
            </>
          ) : (
            <>
              <p>{c.differentNumber}</p>
              {!code && (
                <button type="button" onClick={requestCode} disabled={busy} className={primaryBtn}>
                  {c.start}
                </button>
              )}
              {code && !codeExpired && (
                <div className="space-y-3" role="status">
                  <p className="text-zinc-700 dark:text-zinc-200">
                    {c.stepSend}
                    {whatsappNumber && <span className="font-mono"> {whatsappNumber}</span>}:
                  </p>
                  <p className="font-mono text-2xl font-semibold tracking-widest text-zinc-900 dark:text-zinc-100">
                    {code.code}
                  </p>
                  {assistantDigits && (
                    <a
                      href={`https://wa.me/${assistantDigits}?text=${code.code}`}
                      target="_blank"
                      rel="noopener noreferrer"
                      className={primaryBtn}
                    >
                      {c.openWhatsapp}
                    </a>
                  )}
                  <p>{c.stepEmail}</p>
                  <p>
                    {c.validUntil}{" "}
                    {new Date(code.expiresAt).toLocaleTimeString(lang === "va" ? "ca-ES" : lang, {
                      hour: "2-digit",
                      minute: "2-digit",
                    })}
                  </p>
                </div>
              )}
              {code && codeExpired && (
                <div className="space-y-3" role="status">
                  <p className="text-zinc-700 dark:text-zinc-200">{c.codeExpired}</p>
                  <button
                    type="button"
                    onClick={requestCode}
                    disabled={busy}
                    className={secondaryBtn}
                  >
                    {c.newCode}
                  </button>
                </div>
              )}
            </>
          )}
        </div>
      )}
    </div>
  );
}
