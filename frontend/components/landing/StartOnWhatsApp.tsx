"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import { phoneDigits } from "@/lib/phone-digits";

type Step = "form" | "SENT" | "WAITING";

const COPY = {
  es: {
    label: "Tu número de WhatsApp",
    start: "Empezar",
    sending: "Enviando…",
    hint: "Te escribimos por WhatsApp y lo montamos contigo en el chat. Sin registrarte antes.",
    consentA: "Al continuar aceptas que ExpressAi escriba a este número, los ",
    terms: "términos",
    and: " y la ",
    privacy: "política de privacidad",
    sentTitle: "Te acabamos de escribir",
    sent: "Abre WhatsApp y pulsa «Sí, empezar». El mensaje puede tardar unos minutos. Si ya eres cliente, sigue en tu chat de siempre.",
    waitingTitle: "Te escribiremos pronto",
    waiting: "Estamos preparando tu número de administración. Te escribiremos por WhatsApp en cuanto esté listo. Si ya eres cliente, sigue en tu chat de siempre.",
    other: "Usar otro número",
    bad: "Escribe un número de teléfono completo, con el prefijo del país.",
    failed: "WhatsApp no ha podido entregar el mensaje. Revisa el número e inténtalo de nuevo.",
    limit: "Por hoy ya son bastantes intentos con este número. Prueba mañana.",
    busy: "Ahora mismo hay demasiadas solicitudes. Prueba más tarde.",
    error: "Algo ha fallado. Inténtalo de nuevo.",
  },
  en: {
    label: "Your WhatsApp number",
    start: "Let's start",
    sending: "Sending…",
    hint: "We write to you on WhatsApp and set it up with you in the chat. No sign-up first.",
    consentA: "By continuing you accept that ExpressAi writes to this number, the ",
    terms: "terms",
    and: " and the ",
    privacy: "privacy policy",
    sentTitle: "We've just written to you",
    sent: "Open WhatsApp and tap «Sí, empezar». The message can take a few minutes. If you're already a customer, carry on in your usual chat.",
    waitingTitle: "We'll write to you soon",
    waiting: "We're preparing your admin number. We'll write to you on WhatsApp as soon as it's ready. If you're already a customer, carry on in your usual chat.",
    other: "Use another number",
    bad: "Type a whole phone number, with its country code.",
    failed: "WhatsApp could not deliver the message. Check the number and try again.",
    limit: "That is enough tries with this number for today. Try again tomorrow.",
    busy: "There are too many requests right now. Try again later.",
    error: "Something went wrong. Try again.",
  },
  va: {
    label: "El teu número de WhatsApp",
    start: "Començar",
    sending: "Enviant…",
    hint: "T'escrivim per WhatsApp i ho muntem amb tu en el xat. Sense registrar-te abans.",
    consentA: "En continuar acceptes que ExpressAi escriga a este número, els ",
    terms: "termes",
    and: " i la ",
    privacy: "política de privacitat",
    sentTitle: "T'acabem d'escriure",
    sent: "Obri WhatsApp i prem «Sí, empezar». El missatge pot tardar uns minuts. Si ja eres client, continua en el teu xat de sempre.",
    waitingTitle: "T'escriurem prompte",
    waiting: "Estem preparant el teu número d'administració. T'escriurem per WhatsApp en quant estiga llest. Si ja eres client, continua en el teu xat de sempre.",
    other: "Usar un altre número",
    bad: "Escriu un número de telèfon complet, amb el prefix del país.",
    failed: "WhatsApp no ha pogut entregar el missatge. Revisa el número i torna-ho a intentar.",
    limit: "Per hui ja són prou intents amb este número. Prova demà.",
    busy: "Ara mateix hi ha massa sol·licituds. Prova més tard.",
    error: "Alguna cosa ha fallat. Torna-ho a intentar.",
  },
};

const link =
  "rounded underline underline-offset-2 hover:text-zinc-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]";

/** The way in: a phone, and the rest happens in the chat. `fallback` shows where nobody can write. */
export default function StartOnWhatsApp({ fallback }: { fallback: React.ReactNode }) {
  const { lang, localeLink } = useLanguage();
  const c = pick(COPY, lang);
  const [available, setAvailable] = useState(true);
  const [step, setStep] = useState<Step>("form");
  const [phone, setPhone] = useState("");
  const [bad, setBad] = useState(false);
  const [problem, setProblem] = useState<"failed" | "limit" | "busy" | "error" | null>(null);
  const [busy, setBusy] = useState(false);
  const sending = useRef(false);
  const field = useRef<HTMLInputElement>(null);
  const heading = useRef<HTMLParagraphElement>(null);

  useEffect(() => {
    fetch("/api/start")
      .then((r) => r.json())
      .then((a) => setAvailable(a.available === true))
      .catch(() => setAvailable(false));
  }, []);

  // The button that was pressed is gone: keep the keyboard and the reader here.
  useEffect(() => {
    if (step !== "form") heading.current?.focus({ preventScroll: true });
  }, [step]);

  async function start(e: React.FormEvent) {
    e.preventDefault();
    if (sending.current) return;
    const digits = phoneDigits(phone);
    setProblem(null);
    setBad(!digits);
    if (!digits) {
      field.current?.focus();
      return;
    }
    sending.current = true;
    setBusy(true);
    try {
      const res = await fetch("/api/start", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ phone: digits }),
      });
      const body = await res.json().catch(() => null);
      if (res.ok && (body?.state === "SENT" || body?.state === "WAITING")) setStep(body.state);
      else if (body?.state === "FAILED") setProblem("failed");
      else if (body?.error === "manager_invalid_phone") setBad(true);
      else if (body?.error === "manager_phone_limit") setProblem("limit");
      else if (body?.error === "manager_start_busy") setProblem("busy");
      else setProblem("error");
    } catch {
      setProblem("error");
    } finally {
      sending.current = false;
      setBusy(false);
    }
  }

  if (!available && step === "form") return fallback;

  if (step !== "form") {
    return (
      <div className="w-full max-w-md rounded-2xl border border-zinc-200 bg-white p-5" role="status">
        <p ref={heading} tabIndex={-1} className="text-lg font-bold outline-none">
          {step === "SENT" ? c.sentTitle : c.waitingTitle}
        </p>
        <p className="mt-2 text-pretty text-[15px] leading-relaxed text-zinc-600">{step === "SENT" ? c.sent : c.waiting}</p>
        <button type="button" onClick={() => setStep("form")} className={`mt-3 min-h-[40px] px-2 text-sm text-zinc-500 ${link}`}>
          {c.other}
        </button>
      </div>
    );
  }

  return (
    <form noValidate onSubmit={start} className="w-full max-w-md text-left">
      <label htmlFor="start-phone" className="block text-sm font-semibold text-zinc-800">
        {c.label}
      </label>
      <div className="mt-1.5 flex flex-col gap-2 sm:flex-row">
        <input
          id="start-phone"
          ref={field}
          type="tel"
          inputMode="tel"
          autoComplete="tel"
          value={phone}
          readOnly={busy}
          onChange={(e) => {
            setPhone(e.target.value);
            setBad(false);
          }}
          placeholder="+34 600 000 000"
          aria-invalid={bad || undefined}
          aria-describedby="start-phone-hint"
          className={`min-h-[52px] min-w-0 flex-1 rounded-full border bg-white px-5 text-base outline-none transition focus:ring-2 focus:ring-[#25D366] ${bad ? "border-red-500" : "border-zinc-300"}`}
        />
        <button
          type="submit"
          disabled={busy}
          aria-describedby="start-consent"
          className="inline-flex min-h-[52px] items-center justify-center rounded-full bg-[#25D366] px-7 text-base font-semibold text-[#052e16] transition-colors hover:bg-[#1ebe5d] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 disabled:opacity-60"
        >
          {busy ? c.sending : c.start}
        </button>
      </div>
      <p id="start-phone-hint" role={bad ? "alert" : undefined} className={`mt-2 text-sm ${bad ? "text-red-600" : "text-zinc-600"}`}>
        {bad ? c.bad : c.hint}
      </p>
      {problem && (
        <p role="alert" className="mt-2 text-sm text-red-600">
          {c[problem]}
        </p>
      )}
      {/* Read before the press, because that act is the opt-in. */}
      <p id="start-consent" className="mt-2 text-xs leading-relaxed text-zinc-500">
        {c.consentA}
        <Link href={localeLink("/terms-of-service")} className={link}>{c.terms}</Link>
        {c.and}
        <Link href={localeLink("/privacy-policy")} className={link}>{c.privacy}</Link>.
      </p>
    </form>
  );
}
