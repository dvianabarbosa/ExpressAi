"use client";

import { useCallback, useEffect, useState } from "react";
import QRCode from "qrcode";
import { useLanguage, pick } from "@/lib/language-context";

interface ManagerLinkStatus {
  available: boolean;
  number: string | null;
  confirmationEmailAvailable: boolean;
  linked: boolean;
  maskedPhone: string | null;
  verifiedAt: string | null;
}

interface LinkCode {
  code: string;
  expiresAt: string;
}

const LINK_POLL_MS = 5_000;
const CONFIRM_TTL_MS = 15 * 60_000;

const COPY = {
  en: {
    title: "Manage from WhatsApp",
    intro:
      "Save ExpressAi as a contact and run your assistants by texting or sending voice notes. One link covers all your assistants.",
    warning: "Anyone with that phone can read your customers' conversations.",
    linkedAs: "Linked number",
    openChat: "Open chat",
    unlink: "Unlink",
    unlinkConfirm: "Are you sure you want to unlink this number?",
    confirmUnlink: "Yes, unlink",
    cancel: "Cancel",
    chatCommands: "You can also send /bots, /reset and /unlink in the chat.",
    loading: "Loading…",
    error: "Something went wrong. Try again.",
    retry: "Try again",
    noMail: "Linking is unavailable because this server can't send email yet. Its operator has to set that up.",
    start: "Link my phone",
    stepSend: "1. Open the chat and press send",
    stepEmail: "2. Confirm in the email sent to the address you sign in with.",
    openWhatsapp: "Send in WhatsApp",
    validUntil: "Valid until",
    codeExpired: "This code has expired. If you already sent it, check your email.",
    newCode: "Get a new code",
    linkMessagePrefix: "Link my ExpressAi account: ",
    qrAlt: "QR code to link WhatsApp",
  },
  es: {
    title: "Gestiona desde WhatsApp",
    intro:
      "Guarda ExpressAi como contacto y gestiona tus asistentes escribiendo o enviando notas de voz. Una sola vinculación cubre todos tus asistentes.",
    warning: "Quien tenga ese teléfono podrá leer las conversaciones de tus clientes.",
    linkedAs: "Número vinculado",
    openChat: "Abrir chat",
    unlink: "Desvincular",
    unlinkConfirm: "¿Seguro que quieres desvincular este número?",
    confirmUnlink: "Sí, desvincular",
    cancel: "Cancelar",
    chatCommands: "También puedes enviar /bots, /reset y /unlink en el chat.",
    loading: "Cargando…",
    error: "Algo ha fallado. Inténtalo de nuevo.",
    retry: "Reintentar",
    noMail: "No se puede vincular porque este servidor aún no puede enviar emails. Debe configurarlo quien lo administra.",
    start: "Vincular mi teléfono",
    stepSend: "1. Abre el chat y pulsa enviar",
    stepEmail: "2. Confirma en el email enviado a la dirección con la que inicias sesión.",
    openWhatsapp: "Enviar por WhatsApp",
    validUntil: "Válido hasta las",
    codeExpired: "Este código ha caducado. Si ya lo enviaste, revisa tu email.",
    newCode: "Obtener otro código",
    linkMessagePrefix: "Vincular mi cuenta de ExpressAi: ",
    qrAlt: "Código QR para vincular WhatsApp",
  },
  va: {
    title: "Gestiona des de WhatsApp",
    intro:
      "Guarda ExpressAi com a contacte i gestiona els teus assistents escrivint o enviant notes de veu. Una sola vinculació cobrix tots els teus assistents.",
    warning: "Qui tinga eixe telèfon podrà llegir les converses dels teus clients.",
    linkedAs: "Número vinculat",
    openChat: "Obrir xat",
    unlink: "Desvincular",
    unlinkConfirm: "Segur que vols desvincular este número?",
    confirmUnlink: "Sí, desvincular",
    cancel: "Cancel·lar",
    chatCommands: "També pots enviar /bots, /reset i /unlink en el xat.",
    loading: "Carregant…",
    error: "Alguna cosa ha fallat. Torna-ho a intentar.",
    retry: "Reintentar",
    noMail: "No es pot vincular perquè este servidor encara no pot enviar emails. Ho ha de configurar qui l'administra.",
    start: "Vincular el meu telèfon",
    stepSend: "1. Obri el xat i prem enviar",
    stepEmail: "2. Confirma en l'email enviat a l'adreça amb què inicies sessió.",
    openWhatsapp: "Enviar per WhatsApp",
    validUntil: "Vàlid fins a les",
    codeExpired: "Este codi ha caducat. Si ja l'has enviat, revisa el teu email.",
    newCode: "Obtindre un altre codi",
    linkMessagePrefix: "Vincular el meu compte d'ExpressAi: ",
    qrAlt: "Codi QR per a vincular WhatsApp",
  },
};

export default function ManagerAccessCard() {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const [status, setStatus] = useState<ManagerLinkStatus | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);
  const [code, setCode] = useState<LinkCode | null>(null);
  const [codeExpired, setCodeExpired] = useState(false);
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);
  const [confirmingUnlink, setConfirmingUnlink] = useState(false);

  const load = useCallback(() => {
    fetch("/api/account/manager-link")
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then((s: ManagerLinkStatus) => {
        setStatus(s);
        setError(false);
      })
      .catch(() => setError(true));
  }, []);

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
      fetch("/api/account/manager-link")
        .then((r) => (r.ok ? r.json() : Promise.reject()))
        .then((s: ManagerLinkStatus) => {
          setStatus(s);
          if (s.linked) {
            setCode(null);
          }
        })
        .catch(() => {});
    }, LINK_POLL_MS);
    return () => clearInterval(timer);
  }, [code, linked]);

  useEffect(() => {
    if (!code || !status?.number) {
      setQrDataUrl(null);
      return;
    }
    const cleanNumber = status.number.replace(/\D/g, "");
    const text = `${c.linkMessagePrefix}${code.code}`;
    const waUrl = `https://wa.me/${cleanNumber}?text=${encodeURIComponent(text)}`;
    QRCode.toDataURL(waUrl, {
      margin: 2,
      color: {
        dark: "#000000",
        light: "#ffffff",
      },
      width: 180,
    })
      .then(setQrDataUrl)
      .catch(() => setQrDataUrl(null));
  }, [code, status?.number, c.linkMessagePrefix]);

  async function requestCode() {
    if (busy) return;
    setBusy(true);
    setError(false);
    try {
      const res = await fetch("/api/account/manager-link/code", { method: "POST" });
      if (!res.ok) throw new Error();
      const data = await res.json();
      setCode(data);
      setCodeExpired(false);
    } catch {
      setError(true);
    } finally {
      setBusy(false);
    }
  }

  async function unlink() {
    if (busy) return;
    setBusy(true);
    setError(false);
    try {
      const res = await fetch("/api/account/manager-link", { method: "DELETE" });
      if (!res.ok) throw new Error();
      setCode(null);
      setConfirmingUnlink(false);
      load();
    } catch {
      setError(true);
    } finally {
      setBusy(false);
    }
  }

  if (status && !status.available) {
    return null;
  }

  const primaryBtn =
    "inline-flex items-center justify-center min-h-[40px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50";
  const secondaryBtn =
    "inline-flex items-center justify-center min-h-[40px] border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 text-sm font-medium px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50";
  const dangerBtn =
    "inline-flex items-center justify-center min-h-[40px] bg-red-600 text-white text-sm font-medium px-4 py-2 rounded-lg hover:bg-red-700 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50";

  const managerDigits = status?.number?.replace(/\D/g, "") ?? "";
  const codeSentence = code ? `${c.linkMessagePrefix}${code.code}` : "";
  const sendUrl = managerDigits && code ? `https://wa.me/${managerDigits}?text=${encodeURIComponent(codeSentence)}` : "";
  const openChatUrl = managerDigits ? `https://wa.me/${managerDigits}` : "";

  return (
    <div className="bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6">
      <p className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">{c.title}</p>

      {error && (
        <div className="mt-4 space-y-3" role="alert">
          <p className="text-sm text-red-600 dark:text-red-400">{c.error}</p>
          <button type="button" onClick={load} className={secondaryBtn}>
            {c.retry}
          </button>
        </div>
      )}

      {!status && !error && (
        <p className="mt-4 text-sm text-zinc-500 dark:text-zinc-400" role="status">
          {c.loading}
        </p>
      )}

      {status && !error && status.linked && (
        <div className="mt-4 space-y-4">
          <p className="text-sm text-zinc-700 dark:text-zinc-200">
            {c.linkedAs}: <span className="font-mono">{status.maskedPhone}</span>
          </p>

          {!confirmingUnlink ? (
            <div className="flex flex-wrap gap-2">
              {openChatUrl && (
                <a
                  href={openChatUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className={primaryBtn}
                >
                  {c.openChat}
                </a>
              )}
              <button
                type="button"
                onClick={() => setConfirmingUnlink(true)}
                disabled={busy}
                className={secondaryBtn}
              >
                {c.unlink}
              </button>
            </div>
          ) : (
            <div className="p-3 bg-zinc-50 dark:bg-zinc-800/60 rounded-xl space-y-3 border border-zinc-100 dark:border-zinc-800">
              <p className="text-sm text-zinc-700 dark:text-zinc-200 font-medium">{c.unlinkConfirm}</p>
              <div className="flex flex-wrap gap-2">
                <button
                  type="button"
                  onClick={unlink}
                  disabled={busy}
                  className={dangerBtn}
                >
                  {c.confirmUnlink}
                </button>
                <button
                  type="button"
                  onClick={() => setConfirmingUnlink(false)}
                  disabled={busy}
                  className={secondaryBtn}
                >
                  {c.cancel}
                </button>
              </div>
            </div>
          )}

          <p className="text-xs text-zinc-400 dark:text-zinc-500">{c.chatCommands}</p>
        </div>
      )}

      {status && !error && !status.linked && (
        <div className="mt-3 space-y-4 text-sm text-zinc-500 dark:text-zinc-400">
          <p>{c.intro}</p>

          {!status.confirmationEmailAvailable ? (
            <p className="text-zinc-700 dark:text-zinc-200">{c.noMail}</p>
          ) : (
            <>
              <p>{c.warning}</p>

              {!code && (
                <button
                  type="button"
                  onClick={requestCode}
                  disabled={busy}
                  className={primaryBtn}
                >
                  {c.start}
                </button>
              )}

              {code && !codeExpired && (
                <div className="space-y-4" role="status">
                  <div className="space-y-1">
                    <p className="text-zinc-700 dark:text-zinc-200 font-medium">{c.stepSend}</p>
                    <p className="font-mono text-2xl font-semibold tracking-widest text-zinc-900 dark:text-zinc-100 pt-1">
                      {code.code}
                    </p>
                  </div>

                  {sendUrl && (
                    <div className="flex flex-wrap items-center gap-4">
                      <a
                        href={sendUrl}
                        target="_blank"
                        rel="noopener noreferrer"
                        className={primaryBtn}
                      >
                        {c.openWhatsapp}
                      </a>
                    </div>
                  )}

                  {qrDataUrl && (
                    <div className="hidden md:block">
                      <div className="inline-block bg-white p-2 rounded-xl border border-zinc-200 dark:border-zinc-700 shadow-sm">
                        {/* A data URL made here: nothing for next/image to optimise. */}
                        {/* eslint-disable-next-line @next/next/no-img-element */}
                        <img
                          src={qrDataUrl}
                          alt={c.qrAlt}
                          width={160}
                          height={160}
                          className="block"
                        />
                      </div>
                    </div>
                  )}

                  <div className="space-y-1">
                    <p className="text-zinc-700 dark:text-zinc-200 font-medium">{c.stepEmail}</p>
                    <p className="text-xs text-zinc-400 dark:text-zinc-500">
                      {c.validUntil}{" "}
                      {new Date(code.expiresAt).toLocaleTimeString(lang === "va" ? "ca-ES" : lang, {
                        hour: "2-digit",
                        minute: "2-digit",
                      })}
                    </p>
                  </div>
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
