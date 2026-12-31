"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import BotAvatar from "@/components/BotAvatar";
import PhonePreview, { PhoneBubble } from "@/app/dashboard/PhonePreview";
import PetButton from "@/app/dashboard/PetButton";
import { usePetJump } from "@/app/dashboard/usePetJump";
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

/** The approved WhatsApp message, which exists in Spanish only: the preview shows what arrives. */
const MESSAGE = {
  text: "Hola, soy tu asistente de administración de ExpressAi. Has pedido en el panel que te escriba a este número. ¿Configuramos el asistente que responderá a tus clientes?",
  yes: "Sí, empezar",
  no: "No he sido yo",
};

const COPY = {
  en: {
    title: "Meet your admin assistant",
    intro: "It writes to you on WhatsApp and sets up, with you, the assistant that will answer your customers.",
    phone: "Your WhatsApp number",
    phoneHint: "The phone you want to manage your business from, for example +34 600 000 000. I'll ask for the number that answers your customers later.",
    phoneBad: "Type a whole phone number, with its country code.",
    hint: "Tap me and I'll jump into your phone",
    start: "Write to me on WhatsApp",
    consent:
      "By moving me to the phone you agree that ExpressAi writes to this number about your business. Send /unlink to stop.",
    warning: "Anyone with that phone will be able to manage your assistants.",
    other: "Use another number",
    preview: "Preview",
    empty: "I'll live here",
    sent: "I've just written to you",
    sentBody: "Open WhatsApp on {phone} and tap «Sí, empezar». That tells us the phone is yours.",
    waiting: "Your WhatsApp contact is being prepared",
    waitingBody: "I'll write to {phone} as soon as it is ready. You don't have to do anything else.",
    linked: "I'm in your phone",
    linkedBody: "Continue in WhatsApp: I'm asking about your business there. Your assistant will appear here.",
    here: "Hi, I'm here in your phone! What is your business called?",
    declined: "Whoever has that phone said it wasn't them. Check the number and try again.",
    failed: "WhatsApp could not deliver the message. Check the number and try again.",
    limit: "That is enough tries for today. Try again tomorrow.",
    refused: "We can't write to that number. Use another one.",
    error: "Something went wrong. Try again.",
  },
  es: {
    title: "Te presento a tu asistente de administración",
    intro: "Te escribe por WhatsApp y prepara contigo el asistente que responderá a tus clientes.",
    phone: "Tu número de WhatsApp",
    phoneHint: "El teléfono desde el que quieres gestionar tu negocio, por ejemplo +34 600 000 000. El número que atenderá a tus clientes te lo pregunto después.",
    phoneBad: "Escribe un número de teléfono completo, con el prefijo del país.",
    hint: "Tócame y salto a tu teléfono",
    start: "Escríbeme por WhatsApp",
    consent:
      "Al pasarme al teléfono aceptas que ExpressAi escriba a este número sobre tu negocio. Envía /unlink para dejar de recibir mensajes.",
    warning: "Quien tenga ese teléfono podrá gestionar tus asistentes.",
    other: "Usar otro número",
    preview: "Vista previa",
    empty: "Aquí viviré yo",
    sent: "Te acabo de escribir",
    sentBody: "Abre WhatsApp en el {phone} y pulsa «Sí, empezar». Así sabemos que el teléfono es tuyo.",
    waiting: "Estamos preparando tu contacto de WhatsApp",
    waitingBody: "Escribiré al {phone} en cuanto esté listo. No tienes que hacer nada más.",
    linked: "Ya estoy en tu teléfono",
    linkedBody: "Sigue en WhatsApp: allí te pregunto por tu negocio. Tu asistente aparecerá aquí.",
    here: "¡Hola! Ya estoy aquí, en tu teléfono. ¿Cómo se llama tu negocio?",
    declined: "Quien tiene ese teléfono ha dicho que no lo pidió. Revisa el número e inténtalo de nuevo.",
    failed: "WhatsApp no ha podido entregar el mensaje. Revisa el número e inténtalo de nuevo.",
    limit: "Por hoy ya son bastantes intentos. Prueba mañana.",
    refused: "No podemos escribir a ese número. Usa otro.",
    error: "Algo ha fallado. Inténtalo de nuevo.",
  },
  va: {
    title: "Et presente el teu assistent d'administració",
    intro: "T'escriu per WhatsApp i prepara amb tu l'assistent que respondrà als teus clients.",
    phone: "El teu número de WhatsApp",
    phoneHint: "El telèfon des del qual vols gestionar el teu negoci, per exemple +34 600 000 000. El número que atendrà els teus clients te'l pregunte després.",
    phoneBad: "Escriu un número de telèfon complet, amb el prefix del país.",
    hint: "Toca'm i salte al teu telèfon",
    start: "Escriu-me per WhatsApp",
    consent:
      "En passar-me al telèfon acceptes que ExpressAi escriga a este número sobre el teu negoci. Envia /unlink per a deixar de rebre missatges.",
    warning: "Qui tinga eixe telèfon podrà gestionar els teus assistents.",
    other: "Usar un altre número",
    preview: "Vista prèvia",
    empty: "Ací viuré jo",
    sent: "T'acabe d'escriure",
    sentBody: "Obri WhatsApp en el {phone} i prem «Sí, empezar». Així sabem que el telèfon és teu.",
    waiting: "Estem preparant el teu contacte de WhatsApp",
    waitingBody: "Escriuré al {phone} en quant estiga llest. No has de fer res més.",
    linked: "Ja estic en el teu telèfon",
    linkedBody: "Continua en WhatsApp: allí et pregunte pel teu negoci. El teu assistent apareixerà ací.",
    here: "Hola! Ja estic ací, en el teu telèfon. Com es diu el teu negoci?",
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

const PET = { color: "green" } as const;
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
  return <MoveToPhone phone={phone} name="ExpressAi" avatarUrl={null} look={PET} />;
}

/**
 * What a new owner sees first: the admin assistant beside a phone. Pressing it (or the
 * button) is the opt-in: it jumps into the phone and makes the manager number write to the owner's phone. The phone
 * is linked only when its holder answers that message.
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
  const { pet, phone: phoneRef, jumping, jump } = usePetJump();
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

  const lastMoving = useRef(moving);
  useEffect(() => {
    if (moving && !lastMoving.current && (!document.activeElement || document.activeElement === document.body)) {
      heading.current?.focus({ preventScroll: true });
    }
    lastMoving.current = moving;
  }, [moving]);

  async function start() {
    if (jumping || busy) return;
    const digits = phoneDigits(phone);
    setProblem(null);
    setPhoneBad(!digits);
    if (!digits) {
      field.current?.focus();
      return;
    }
    // Closes the on-screen keyboard, which would cover the phone.
    field.current?.blur();
    await jump((landed) => send(digits, landed));
  }

  /** True when the screen moves on, which waits for the pet to land. */
  async function send(digits: string, landed: Promise<unknown>): Promise<boolean> {
    setBusy(true);
    try {
      const res = await fetch("/api/account/manager-invite", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ phone: digits }),
      });
      const body = await res.json().catch(() => null);
      if (res.ok) {
        await landed;
        setInvite(body);
        setAgain(false);
        return onItsWay(body?.state);
      }
      // No reason given: a gateway gave up, not our server.
      if (!body?.error) throw new Error();
      switch (body.error) {
        case "manager_template_pending":
          await landed;
          setInvite((i) => i && { ...i, templateReady: false });
          return true;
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
          await landed;
          onAssistant();
          await load();
          return true;
        default:
          setProblem(c.error);
      }
    } catch {
      // The message may have gone out: ask before offering to send another.
      await landed;
      const now = await load().catch(() => null);
      if (!again && onItsWay(now)) return true;
      setProblem(c.error);
    } finally {
      setBusy(false);
    }
    return false;
  }

  const codeWay = !!invite && !moving && !invite.templateReady;
  if (invite === undefined) return null;
  if (!invite || (!invite.available && !moving)) return fallback;
  if (codeWay) return <CodeWay onAssistant={onAssistant} />;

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
      className="grid items-center gap-6 rounded-xl border border-zinc-100 bg-white p-5 dark:border-zinc-800 dark:bg-zinc-900 sm:grid-cols-[1fr_auto] md:p-8"
    >
      <div className="min-w-0">
        <h1 id="admin-first-title" ref={heading} tabIndex={-1} className="text-xl font-bold outline-none md:text-2xl">
          {state === "SENT" ? c.sent : state === "WAITING" ? c.waiting : state === "LINKED" ? c.linked : c.title}
        </h1>

        {moving ? (
          <>
            <p role="status" className="mt-2 max-w-prose text-sm text-zinc-600 dark:text-zinc-300">
              {state === "SENT" ? to(c.sentBody) : state === "WAITING" ? to(c.waitingBody) : c.linkedBody}
            </p>
            <div className="mt-4 flex flex-wrap items-center gap-2">
              {state !== "LINKED" && (
                <button type="button" onClick={() => setAgain(true)} className={QUIET}>
                  {c.other}
                </button>
              )}
            </div>
          </>
        ) : (
          <form
            noValidate
            onSubmit={(e) => {
              e.preventDefault();
              start();
            }}
          >
            <p className="mt-2 max-w-prose text-sm text-zinc-500 dark:text-zinc-400">{c.intro}</p>
            <label htmlFor="business-phone" className="mt-5 block text-sm font-medium text-zinc-700 dark:text-zinc-200">
              {c.phone}
            </label>
            <input
              id="business-phone"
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
              aria-describedby="business-phone-hint"
              className={`mt-1 w-full max-w-xs rounded-lg border bg-white px-4 py-2.5 text-base outline-none transition focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500 sm:text-sm ${phoneBad ? "border-red-500" : "border-zinc-200 dark:border-zinc-700"}`}
            />
            <p
              id="business-phone-hint"
              role={phoneBad ? "alert" : undefined}
              className={`mt-1 text-xs ${phoneBad ? "text-red-600 dark:text-red-400" : "text-zinc-500 dark:text-zinc-400"}`}
            >
              {phoneBad ? c.phoneBad : c.phoneHint}
            </p>

            <PetButton ref={pet} jumping={jumping} name="ExpressAi" avatarUrl={null} look={PET} hint={c.hint} consentId="admin-first-consent" onPress={start} />

            {trouble && (
              <p role="alert" className="mt-3 text-sm text-red-600 dark:text-red-400">
                {trouble}
              </p>
            )}
            <div className="mt-4 flex flex-wrap items-center gap-2">
              <button type="submit" aria-describedby="admin-first-consent" disabled={busy || jumping} className={PRIMARY}>
                {c.start}
              </button>
            </div>
            {/* Read before the press, because that act is the opt-in. */}
            <p id="admin-first-consent" className="mt-3 max-w-prose text-xs text-zinc-500 dark:text-zinc-400">
              {c.consent} {c.warning}
            </p>
          </form>
        )}
      </div>

      <PhonePreview
        ref={phoneRef}
        label={c.preview}
        face={moving ? <BotAvatar name="ExpressAi" avatarUrl={null} pet={PET} className="w-7 h-7" /> : undefined}
        empty={moving ? null : c.empty}
        footer={
          state === "SENT" ? (
            <div className="space-y-1 border-t border-zinc-200 bg-white p-2 text-center text-xs font-medium text-green-700 dark:border-zinc-800 dark:bg-zinc-900 dark:text-[#25D366]">
              <p className="rounded-lg border border-zinc-200 py-1.5 dark:border-zinc-700">{MESSAGE.yes}</p>
              <p className="rounded-lg border border-zinc-200 py-1.5 dark:border-zinc-700">{MESSAGE.no}</p>
            </div>
          ) : null
        }
      >
        {state === "SENT" && <PhoneBubble>{MESSAGE.text}</PhoneBubble>}
        {state === "LINKED" && <PhoneBubble>{c.here}</PhoneBubble>}
      </PhonePreview>
    </section>
  );
}
