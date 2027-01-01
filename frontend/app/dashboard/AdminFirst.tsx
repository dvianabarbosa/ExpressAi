"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import MoveToPhone, { useMoveToPhone } from "@/app/dashboard/bots/[id]/MoveToPhone";

type State = "NONE" | "WAITING" | "SENT" | "FAILED" | "DECLINED" | "LINKED";

interface Invite {
  state: State;
  maskedPhone: string | null;
  available: boolean;
  /** False only while the account's number waits for Meta to approve the first message. */
  templateReady: boolean;
}

const POLL_MS = 5_000;

const COPY = {
  en: {
    title: "Let's start with your phone",
    intro: "Your admin assistant writes to you on WhatsApp and sets up, with you, the assistant that will answer your customers.",
    phone: "Your WhatsApp number",
    phoneHint: "The phone you want to manage your business from, business or personal, for example +34 600 000 000. We'll ask for the number that answers your customers later.",
    phoneBad: "Type a whole phone number, with its country code.",
    start: "Let's start",
    consent: "By continuing you agree that ExpressAi writes to this number about your business. Send /unlink to stop.",
    warning: "Anyone with that phone will be able to manage your assistants.",
    other: "Use another number",
    sent: "We've just written to you",
    sentBody: "Open WhatsApp on {phone} and tap «Sí, empezar». To check it's you, we then email you a code: type it in that chat and your assistant starts setting up your business with you.",
    sentWait: "The message can take a few minutes to arrive. You don't need to send it again.",
    waiting: "Your WhatsApp contact is being prepared",
    waitingBody: "We'll write to {phone} as soon as it is ready. You don't have to do anything else.",
    linked: "Your phone is registered",
    linkedBody: "Continue in WhatsApp: your assistant is asking about your business there. What you set up will appear here.",
    declined: "Whoever has that phone said it wasn't them. Check the number and try again.",
    failed: "WhatsApp could not deliver the message. Check the number and try again.",
    limit: "That is enough tries for today. Try again tomorrow.",
    refused: "We can't write to that number. Use another one.",
    error: "Something went wrong. Try again.",
  },
  es: {
    title: "Empecemos por tu teléfono",
    intro: "Tu asistente de administración te escribe por WhatsApp y prepara contigo el asistente que responderá a tus clientes.",
    phone: "Tu número de WhatsApp",
    phoneHint: "El teléfono desde el que quieres gestionar tu negocio, de empresa o personal, por ejemplo +34 600 000 000. El número que atenderá a tus clientes te lo preguntamos después.",
    phoneBad: "Escribe un número de teléfono completo, con el prefijo del país.",
    start: "Empezar",
    consent: "Al continuar aceptas que ExpressAi escriba a este número sobre tu negocio. Envía /unlink para dejar de recibir mensajes.",
    warning: "Quien tenga ese teléfono podrá gestionar tus asistentes.",
    other: "Usar otro número",
    sent: "Te acabamos de escribir",
    sentBody: "Abre WhatsApp en el {phone} y pulsa «Sí, empezar». Para comprobar que eres tú, te enviamos un código por email: escríbelo en ese chat y tu asistente empezará a preparar tu negocio contigo.",
    sentWait: "El mensaje puede tardar unos minutos en llegar. No hace falta que lo pidas otra vez.",
    waiting: "Estamos preparando tu contacto de WhatsApp",
    waitingBody: "Escribiremos al {phone} en cuanto esté listo. No tienes que hacer nada más.",
    linked: "Tu teléfono está registrado",
    linkedBody: "Sigue en WhatsApp: allí tu asistente te pregunta por tu negocio. Lo que prepares aparecerá aquí.",
    declined: "Quien tiene ese teléfono ha dicho que no lo pidió. Revisa el número e inténtalo de nuevo.",
    failed: "WhatsApp no ha podido entregar el mensaje. Revisa el número e inténtalo de nuevo.",
    limit: "Por hoy ya son bastantes intentos. Prueba mañana.",
    refused: "No podemos escribir a ese número. Usa otro.",
    error: "Algo ha fallado. Inténtalo de nuevo.",
  },
  va: {
    title: "Comencem pel teu telèfon",
    intro: "El teu assistent d'administració t'escriu per WhatsApp i prepara amb tu l'assistent que respondrà als teus clients.",
    phone: "El teu número de WhatsApp",
    phoneHint: "El telèfon des del qual vols gestionar el teu negoci, d'empresa o personal, per exemple +34 600 000 000. El número que atendrà els teus clients te'l preguntem després.",
    phoneBad: "Escriu un número de telèfon complet, amb el prefix del país.",
    start: "Començar",
    consent: "En continuar acceptes que ExpressAi escriga a este número sobre el teu negoci. Envia /unlink per a deixar de rebre missatges.",
    warning: "Qui tinga eixe telèfon podrà gestionar els teus assistents.",
    other: "Usar un altre número",
    sent: "T'acabem d'escriure",
    sentBody: "Obri WhatsApp en el {phone} i prem «Sí, empezar». Per a comprovar que eres tu, t'enviem un codi per email: escriu-lo en eixe xat i el teu assistent començarà a preparar el teu negoci amb tu.",
    sentWait: "El missatge pot tardar uns minuts a arribar. No cal que el demanes una altra vegada.",
    waiting: "Estem preparant el teu contacte de WhatsApp",
    waitingBody: "Escriurem al {phone} en quant estiga llest. No has de fer res més.",
    linked: "El teu telèfon està registrat",
    linkedBody: "Continua en WhatsApp: allí el teu assistent et pregunta pel teu negoci. El que prepares apareixerà ací.",
    declined: "Qui té eixe telèfon ha dit que no ho va demanar. Revisa el número i torna-ho a intentar.",
    failed: "WhatsApp no ha pogut entregar el missatge. Revisa el número i torna-ho a intentar.",
    limit: "Per hui ja són prou intents. Prova demà.",
    refused: "No podem escriure a eixe número. Usa'n un altre.",
    error: "Alguna cosa ha fallat. Torna-ho a intentar.",
  },
};

/** The message is out or queued, or the phone already linked. */
const onItsWay = (state?: State | null) => state === "SENT" || state === "WAITING" || state === "LINKED";

/** International digits, or null. A nine-digit Spanish number gets its prefix. */
function phoneDigits(value: string): string | null {
  const plus = value.trim().startsWith("+");
  let digits = value.replace(/\D/g, "");
  if (!plus && digits.startsWith("00")) digits = digits.slice(2);
  else if (!plus && /^[6-9]\d{8}$/.test(digits)) digits = `34${digits}`;
  return /^[1-9]\d{8,14}$/.test(digits) ? digits : null;
}

const PRIMARY =
  "inline-flex items-center justify-center min-h-[40px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50";
const QUIET =
  "inline-flex min-h-[40px] items-center rounded-lg px-3 py-2 text-sm text-zinc-500 transition-colors hover:bg-zinc-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] dark:text-zinc-400 dark:hover:bg-zinc-800";

/** Until Meta has approved the first message the owner writes first. Mounted only then, because
 *  asking for the link status can reserve a manager number for the account. */
function CodeWay({ onAssistant }: { onAssistant: () => void }) {
  const phone = useMoveToPhone(true);
  const linked = !!phone.link.status?.linked;
  useEffect(() => {
    if (!linked) return;
    const timer = setInterval(() => !document.hidden && onAssistant(), POLL_MS);
    return () => clearInterval(timer);
  }, [linked, onAssistant]);
  return <MoveToPhone phone={phone} name="ExpressAi" />;
}

/**
 * What a new owner sees first: one panel that registers the phone they manage the business from.
 * The manager number then writes to it. The phone is linked only when its holder accepts there and
 * types, in that chat, the code mailed to the account.
 *
 * `onAssistant` runs while the owner is being set up, so the page can notice the assistant the
 * manager creates. `fallback` is shown to an account this cannot serve.
 */
export default function AdminFirst({ onAssistant, fallback }: { onAssistant: () => void; fallback: React.ReactNode }) {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const [invite, setInvite] = useState<Invite | null | undefined>(undefined);
  const [phone, setPhone] = useState("");
  const [phoneBad, setPhoneBad] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const sending = useRef(false);
  const field = useRef<HTMLInputElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const [again, setAgain] = useState(false);

  const load = useCallback(
    () =>
      fetch("/api/account/manager-invite")
        .then((r) => (r.ok ? r.json() : Promise.reject()))
        .then((next: Invite) => {
          setInvite(next);
          return next.state;
        }),
    [],
  );

  useEffect(() => {
    load().catch(() => setInvite(null));
  }, [load]);

  const state = invite?.state;
  const moving = state === "LINKED" || (!again && (state === "WAITING" || state === "SENT"));
  useEffect(() => {
    if (!moving) return;
    const timer = setInterval(() => {
      if (document.hidden) return;
      if (state === "LINKED") onAssistant();
      else load().catch(() => {});
    }, POLL_MS);
    return () => clearInterval(timer);
  }, [moving, state, load, onAssistant]);

  // The button that was pressed is gone on the next step: keep the keyboard and the reader here.
  const lastMoving = useRef(moving);
  useEffect(() => {
    const at = document.activeElement;
    if (moving && !lastMoving.current && (!at || at === document.body)) {
      heading.current?.focus({ preventScroll: true });
    }
    lastMoving.current = moving;
  }, [moving]);

  async function start(e: React.FormEvent) {
    e.preventDefault();
    if (sending.current) return;
    const digits = phoneDigits(phone);
    setProblem(null);
    setPhoneBad(!digits);
    if (!digits) {
      field.current?.focus();
      return;
    }
    sending.current = true;
    setBusy(true);
    try {
      const res = await fetch("/api/account/manager-invite", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ phone: digits }),
      });
      const body = await res.json().catch(() => null);
      if (res.ok && body) {
        setInvite(body);
        setAgain(false);
        return;
      }
      // No reason given: a gateway gave up, not our server.
      if (!body?.error) throw new Error();
      switch (body.error) {
        case "manager_template_pending":
          setInvite((i) => i && { ...i, templateReady: false });
          break;
        case "manager_invalid_phone":
          setPhoneBad(true);
          break;
        case "manager_account_limit":
        case "manager_phone_limit":
          setProblem(c.limit);
          break;
        case "manager_phone_unavailable":
        case "manager_own_number":
          setProblem(c.refused);
          break;
        case "manager_already_linked":
        case "manager_has_assistant":
          // Done meanwhile, in WhatsApp or another tab.
          onAssistant();
          await load();
          break;
        default:
          setProblem(c.error);
      }
    } catch {
      // The message may have gone out: ask before offering to send another.
      const now = await load().catch(() => null);
      if (again || !onItsWay(now)) setProblem(c.error);
    } finally {
      sending.current = false;
      setBusy(false);
    }
  }

  if (invite === undefined) return null;
  if (!invite || (!invite.available && !moving)) return fallback;
  if (!moving && !invite.templateReady) return <CodeWay onAssistant={onAssistant} />;

  const to = (text: string) => {
    const [before, after] = text.split("{phone}");
    return (
      <>
        {before}
        <span className="font-mono">{invite.maskedPhone}</span>
        {after}
      </>
    );
  };
  const trouble = problem ?? (state === "DECLINED" ? c.declined : state === "FAILED" ? c.failed : null);

  return (
    <section
      aria-labelledby="admin-first-title"
      className="max-w-2xl rounded-xl border border-zinc-100 bg-white p-5 dark:border-zinc-800 dark:bg-zinc-900 md:p-8"
    >
      <h1 id="admin-first-title" ref={heading} tabIndex={-1} className="text-xl font-bold outline-none md:text-2xl">
        {!moving ? c.title : state === "SENT" ? c.sent : state === "WAITING" ? c.waiting : c.linked}
      </h1>

      {moving ? (
        <>
          <p role="status" className="mt-2 max-w-prose text-sm text-zinc-600 dark:text-zinc-300">
            {state === "LINKED" ? c.linkedBody : to(state === "SENT" ? c.sentBody : c.waitingBody)}
          </p>
          {state === "SENT" && (
            <p className="mt-2 max-w-prose text-sm text-zinc-500 dark:text-zinc-400">{c.sentWait}</p>
          )}
          {state !== "LINKED" && (
            <button type="button" onClick={() => setAgain(true)} className={`mt-4 ${QUIET}`}>
              {c.other}
            </button>
          )}
        </>
      ) : (
        <form noValidate onSubmit={start}>
          <p className="mt-2 max-w-prose text-sm text-zinc-500 dark:text-zinc-400">{c.intro}</p>
          <label htmlFor="admin-phone" className="mt-5 block text-sm font-medium text-zinc-700 dark:text-zinc-200">
            {c.phone}
          </label>
          <input
            id="admin-phone"
            ref={field}
            type="tel"
            inputMode="tel"
            autoComplete="tel"
            value={phone}
            readOnly={busy}
            onChange={(e) => {
              setPhone(e.target.value);
              setPhoneBad(false);
            }}
            placeholder="+34 600 000 000"
            aria-invalid={phoneBad || undefined}
            aria-describedby="admin-phone-hint"
            className={`mt-1 w-full max-w-xs rounded-lg border bg-white px-4 py-2.5 text-base outline-none transition focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500 sm:text-sm ${phoneBad ? "border-red-500" : "border-zinc-200 dark:border-zinc-700"}`}
          />
          <p
            id="admin-phone-hint"
            role={phoneBad ? "alert" : undefined}
            className={`mt-1 max-w-prose text-xs ${phoneBad ? "text-red-600 dark:text-red-400" : "text-zinc-500 dark:text-zinc-400"}`}
          >
            {phoneBad ? c.phoneBad : c.phoneHint}
          </p>

          {trouble && (
            <p role="alert" className="mt-3 text-sm text-red-600 dark:text-red-400">
              {trouble}
            </p>
          )}
          <button type="submit" aria-describedby="admin-first-consent" disabled={busy} className={`mt-4 ${PRIMARY}`}>
            {c.start}
          </button>
          {/* Read before the press, because that act is the opt-in. */}
          <p id="admin-first-consent" className="mt-3 max-w-prose text-xs text-zinc-500 dark:text-zinc-400">
            {c.consent} {c.warning}
          </p>
        </form>
      )}
    </section>
  );
}
