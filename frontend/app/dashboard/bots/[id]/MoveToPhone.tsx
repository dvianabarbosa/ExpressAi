"use client";

import { useEffect, useRef, useState, useSyncExternalStore } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import BotAvatar from "@/components/BotAvatar";
import type { PetLook } from "@/lib/assistant-pets";
import { useManagerLink } from "@/app/dashboard/useManagerLink";

/** "Not now" is remembered in this browser; the same link stays available under Account. */
const LATER_KEY = "expressai:move-to-phone-later";

const COPY = {
  en: {
    title: "Take {name} with you",
    intro: "Run your business by texting or sending voice notes. One link covers all your assistants.",
    hint: "Hold me and drag me onto the phone",
    start: "Move to my phone",
    later: "Not now",
    warning: "Anyone with that phone can read your customers' conversations.",
    preview: "Preview",
    empty: "Drop me here",
    ask: "Hi! Want me in your real phone? Send me the message below and I'll answer you there.",
    here: "Hi, I'm here in your phone! How can I help?",
    almost: "Two steps and {name} is there",
    stepSend: "Send the message from your phone, as it is.",
    stepScan: "Scan the code with your phone, or send the message from WhatsApp on this device.",
    stepEmail: "Open the email we send to your sign-in address and confirm.",
    consent: "By moving me to your phone you agree to get WhatsApp messages from ExpressAi about your business. Send /unlink to stop.",
    send: "Send in WhatsApp",
    validUntil: "Valid until",
    expired: "This code has expired. If you already sent it, check your email.",
    newCode: "Get a new code",
    done: "{name} is in your phone",
    doneBody: "Save the contact and write whenever you like. It is linked to",
    openChat: "Open chat",
    close: "Close",
    error: "Something went wrong. Try again.",
    qrAlt: "QR code to send the message from your phone",
    prefix: "Link my ExpressAi account: ",
  },
  es: {
    title: "Llévate a {name} contigo",
    intro: "Gestiona tu negocio escribiendo o enviando notas de voz. Una sola vinculación cubre todos tus asistentes.",
    hint: "Mantenme pulsado y arrástrame al teléfono",
    start: "Pasar a mi teléfono",
    later: "Ahora no",
    warning: "Quien tenga ese teléfono podrá leer las conversaciones de tus clientes.",
    preview: "Vista previa",
    empty: "Suéltame aquí",
    ask: "¡Hola! ¿Me quieres en tu teléfono de verdad? Envíame el mensaje de abajo y te contesto allí.",
    here: "¡Hola! Ya estoy aquí, en tu teléfono. ¿En qué te ayudo?",
    almost: "Dos pasos y {name} estará allí",
    stepSend: "Envía el mensaje desde tu teléfono, tal como está.",
    stepScan: "Escanea el código con tu teléfono, o envía el mensaje desde WhatsApp en este dispositivo.",
    stepEmail: "Abre el email que enviamos a la dirección con la que inicias sesión y confirma.",
    consent: "Al pasarme a tu teléfono aceptas recibir mensajes de WhatsApp de ExpressAi sobre tu negocio. Envía /unlink para dejar de recibirlos.",
    send: "Enviar por WhatsApp",
    validUntil: "Válido hasta las",
    expired: "Este código ha caducado. Si ya lo enviaste, revisa tu email.",
    newCode: "Obtener otro código",
    done: "{name} ya está en tu teléfono",
    doneBody: "Guarda el contacto y escribe cuando quieras. Está vinculado al",
    openChat: "Abrir chat",
    close: "Cerrar",
    error: "Algo ha fallado. Inténtalo de nuevo.",
    qrAlt: "Código QR para enviar el mensaje desde tu teléfono",
    prefix: "Vincular mi cuenta de ExpressAi: ",
  },
  va: {
    title: "Emporta't {name} amb tu",
    intro: "Gestiona el teu negoci escrivint o enviant notes de veu. Una sola vinculació cobrix tots els teus assistents.",
    hint: "Mantín-me premut i arrossega'm al telèfon",
    start: "Passar al meu telèfon",
    later: "Ara no",
    warning: "Qui tinga eixe telèfon podrà llegir les converses dels teus clients.",
    preview: "Vista prèvia",
    empty: "Solta'm ací",
    ask: "Hola! Em vols en el teu telèfon de veritat? Envia'm el missatge de baix i et conteste allí.",
    here: "Hola! Ja estic ací, en el teu telèfon. En què et puc ajudar?",
    almost: "Dos passos i {name} estarà allí",
    stepSend: "Envia el missatge des del teu telèfon, tal com està.",
    stepScan: "Escaneja el codi amb el teu telèfon, o envia el missatge des de WhatsApp en este dispositiu.",
    stepEmail: "Obri l'email que enviem a l'adreça amb què inicies sessió i confirma.",
    consent: "En passar-me al teu telèfon acceptes rebre missatges de WhatsApp d'ExpressAi sobre el teu negoci. Envia /unlink per a deixar de rebre'ls.",
    send: "Enviar per WhatsApp",
    validUntil: "Vàlid fins a les",
    expired: "Este codi ha caducat. Si ja l'has enviat, revisa el teu email.",
    newCode: "Obtindre un altre codi",
    done: "{name} ja està en el teu telèfon",
    doneBody: "Guarda el contacte i escriu quan vulgues. Està vinculat al",
    openChat: "Obrir xat",
    close: "Tancar",
    error: "Alguna cosa ha fallat. Torna-ho a intentar.",
    qrAlt: "Codi QR per a enviar el missatge des del teu telèfon",
    prefix: "Vincular el meu compte d'ExpressAi: ",
  },
};

function readLater() {
  try {
    return localStorage.getItem(LATER_KEY) === "1";
  } catch {
    return false;
  }
}

/** Held by the page, because the pet that gets dragged and the phone it lands on share it. */
export function useMoveToPhone() {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const link = useManagerLink(c.prefix);
  const { status, code } = link;
  const later = useSyncExternalStore(() => () => {}, readLater, () => true);
  const [closed, setClosed] = useState(false);
  // An owner who was already linked never sees this; one who links here sees it finish.
  const [started, setStarted] = useState(false);
  if (code && !started) setStarted(true);

  const offered = !!status?.available && !!status.number && status.confirmationEmailAvailable && !status.linked && !later;
  const visible = !closed && (started || offered);
  return {
    c,
    lang,
    link,
    visible,
    accepts: visible && !status?.linked && !code,
    dismiss: () => {
      setClosed(true);
      if (status?.linked) return;
      try {
        localStorage.setItem(LATER_KEY, "1");
      } catch {
        // Private mode: closed until the next visit.
      }
    },
  };
}

const PRIMARY =
  "inline-flex items-center justify-center min-h-[40px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50";
const QUIET =
  "inline-flex items-center justify-center min-h-[40px] text-sm text-zinc-500 dark:text-zinc-400 px-3 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]";

/**
 * The first thing a new owner does with their assistant: drag the pet onto a phone. The phone is a
 * preview; dropping the pet only prepares the message that links the owner's real WhatsApp, and
 * the greeting appears once the server says the phone is linked, never before.
 */
export default function MoveToPhone({
  phone,
  name,
  avatarUrl,
  look,
  onPointerDown,
  dragging,
  dropRing,
}: {
  phone: ReturnType<typeof useMoveToPhone>;
  name: string;
  avatarUrl: string | null;
  look: PetLook | null;
  onPointerDown: (e: React.PointerEvent<HTMLElement>) => void;
  dragging: boolean;
  dropRing: string;
}) {
  const { c, lang, link, visible, accepts, dismiss } = phone;
  const { status, code, codeExpired, busy, error } = link;
  const heading = useRef<HTMLHeadingElement>(null);
  const linked = !!status?.linked;
  const step = linked ? "done" : code ? "send" : "drop";

  // The button that was pressed is gone on the next step: keep the keyboard and the reader here.
  // The last step arrives on its own, so never take the focus from a field being typed in.
  const last = useRef(step);
  useEffect(() => {
    const at = document.activeElement;
    const free = !at || at === document.body || !!heading.current?.closest("section")?.contains(at);
    if (last.current !== step && free) heading.current?.focus({ preventScroll: true });
    last.current = step;
  }, [step]);

  if (!visible) return null;

  const named = (text: string) => text.replace("{name}", () => name);
  const face = (size: string, live = false) => (
    <BotAvatar name={name} avatarUrl={avatarUrl} pet={look} className={size} live={live} />
  );

  return (
    <section
      aria-labelledby="move-to-phone-title"
      className="mb-8 grid items-center gap-6 rounded-xl border border-zinc-100 bg-white p-5 dark:border-zinc-800 dark:bg-zinc-900 sm:grid-cols-[1fr_auto] md:p-6"
    >
      <div className="min-w-0">
        <h2 id="move-to-phone-title" ref={heading} tabIndex={-1} className="text-lg font-semibold break-words outline-none">
          {named(step === "done" ? c.done : step === "send" ? c.almost : c.title)}
        </h2>

        {step === "drop" && (
          <>
            <p className="mt-1 max-w-prose text-sm text-zinc-500 dark:text-zinc-400">{c.intro}</p>
            <div className="mt-4 flex items-center gap-4">
              <span
                onPointerDown={accepts ? onPointerDown : undefined}
                onDragStart={(e) => e.preventDefault()}
                onContextMenu={(e) => e.preventDefault()}
                className={`inline-flex shrink-0 cursor-grab touch-none select-none [-webkit-touch-callout:none] ${dragging ? "opacity-30" : ""}`}
              >
                {face("w-24 h-24 sm:w-28 sm:h-28", true)}
              </span>
              <p className="text-sm font-medium text-zinc-700 dark:text-zinc-200">{c.hint}</p>
            </div>
            <div className="mt-4 flex flex-wrap items-center gap-2">
              <button type="button" onClick={link.requestCode} disabled={busy} className={PRIMARY}>
                {c.start}
              </button>
              <button type="button" onClick={dismiss} className={QUIET}>
                {c.later}
              </button>
            </div>
            {/* Read before the drop or the press, because that act is the opt-in. */}
            <p className="mt-3 max-w-prose text-xs text-zinc-500 dark:text-zinc-400">
              {c.consent} {c.warning}
            </p>
          </>
        )}

        {step === "send" && !codeExpired && (
          <div className="mt-3 flex flex-wrap items-start gap-5">
            <div className="min-w-0 flex-1 basis-64">
              <ol className="list-decimal space-y-2 pl-5 text-sm text-zinc-700 dark:text-zinc-200">
                <li>
                  <span className="md:hidden">{c.stepSend}</span>
                  <span className="hidden md:inline">{c.stepScan}</span>
                </li>
                <li>{c.stepEmail}</li>
              </ol>
              <a href={link.sendUrl} target="_blank" rel="noopener noreferrer" className={`mt-4 ${PRIMARY}`}>
                {c.send}
              </a>
              <p className="mt-3 text-xs text-zinc-500 dark:text-zinc-400">
                {c.validUntil}{" "}
                {code &&
                  new Date(code.expiresAt).toLocaleTimeString(lang === "va" ? "ca-ES" : lang, {
                    hour: "2-digit",
                    minute: "2-digit",
                  })}
              </p>
            </div>
            {link.qrDataUrl && (
              <div className="hidden rounded-xl border border-zinc-200 bg-white p-2 dark:border-zinc-700 md:block">
                {/* A data URL made here: nothing for next/image to optimise. */}
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img src={link.qrDataUrl} alt={c.qrAlt} width={148} height={148} className="block" />
              </div>
            )}
          </div>
        )}

        {step === "send" && codeExpired && (
          <div className="mt-3 space-y-3" role="status">
            <p className="text-sm text-zinc-700 dark:text-zinc-200">{c.expired}</p>
            <button type="button" onClick={link.requestCode} disabled={busy} className={PRIMARY}>
              {c.newCode}
            </button>
          </div>
        )}

        {step === "done" && (
          <>
            <p className="mt-1 text-sm text-zinc-500 dark:text-zinc-400" role="status">
              {c.doneBody} <span className="font-mono">{status?.maskedPhone}</span>.
            </p>
            <div className="mt-4 flex flex-wrap gap-2">
              <a href={link.openChatUrl} target="_blank" rel="noopener noreferrer" className={PRIMARY}>
                {c.openChat}
              </a>
              <button type="button" onClick={dismiss} className={QUIET}>
                {c.close}
              </button>
            </div>
          </>
        )}

        {error && (
          <p role="alert" className="mt-3 text-sm text-red-600 dark:text-red-400">
            {c.error}
          </p>
        )}
      </div>

      {/* The phone: a drawing of a WhatsApp chat, so a screen reader gets the steps, not this. */}
      <div
        data-drop-channel={accepts ? "PHONE" : undefined}
        aria-hidden="true"
        className={`mx-auto flex h-80 w-56 shrink-0 flex-col overflow-hidden rounded-[1.75rem] border-4 border-zinc-300 bg-zinc-50 dark:border-zinc-700 dark:bg-zinc-950 ${dropRing}`}
      >
        <div className="flex items-center gap-2 border-b border-zinc-200 bg-white px-3 py-2 dark:border-zinc-800 dark:bg-zinc-900">
          {step === "drop" ? (
            <span className="h-7 w-7 rounded-full border border-dashed border-zinc-300 dark:border-zinc-600" />
          ) : (
            face("w-7 h-7")
          )}
          <span className="text-xs font-semibold text-zinc-800 dark:text-zinc-100">ExpressAi</span>
          <span className="ml-auto text-[11px] text-zinc-500 dark:text-zinc-400">{c.preview}</span>
        </div>

        <div className="flex min-h-0 flex-1 flex-col justify-end gap-2 p-3">
          {step === "drop" ? (
            <div className="flex flex-1 items-center justify-center rounded-2xl border-2 border-dashed border-zinc-300 text-sm font-medium text-zinc-500 dark:border-zinc-700 dark:text-zinc-400">
              {c.empty}
            </div>
          ) : (
            <p className="max-w-[90%] self-start rounded-2xl rounded-bl-sm border border-zinc-200 bg-white px-3 py-2 text-xs text-zinc-800 dark:border-zinc-700 dark:bg-zinc-800 dark:text-zinc-100">
              {step === "done" ? c.here : c.ask}
            </p>
          )}
        </div>

        {step === "send" && !codeExpired && (
          <div className="flex items-end gap-2 border-t border-zinc-200 bg-white p-2 dark:border-zinc-800 dark:bg-zinc-900">
            <span className="min-w-0 flex-1 rounded-2xl border border-zinc-200 px-3 py-1.5 text-xs break-words text-zinc-700 dark:border-zinc-700 dark:text-zinc-200">
              {link.message}
            </span>
            <a
              href={link.sendUrl}
              target="_blank"
              rel="noopener noreferrer"
              tabIndex={-1}
              className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-[#25D366] text-[#052e16] hover:bg-[#1ebe5d]"
            >
              <svg className="h-4 w-4" fill="currentColor" viewBox="0 0 24 24"><path d="M3 20.5 21.5 12 3 3.5v6.6l12 1.9-12 1.9z" /></svg>
            </a>
          </div>
        )}
      </div>
    </section>
  );
}
