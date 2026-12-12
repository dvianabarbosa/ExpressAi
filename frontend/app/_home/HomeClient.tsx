"use client";

import Link from "next/link";
import { useEffect, useId, useRef, useState } from "react";
import { useSession } from "next-auth/react";
import CookieConsent from "@/components/CookieConsent";
import AssistantMascot from "@/components/landing/AssistantMascot";
import BotSimulator from "@/components/landing/BotSimulator";
import { waMeHref } from "@/components/WhatsAppFab";
import { LanguageProvider, useLanguage, pick, type Lang } from "@/lib/language-context";
import { BCP47 } from "@/lib/locale-routes";
import { CONTACT_EMAIL, OPERATOR_NAME } from "@/lib/operator-info";

/*
 * The landing is the owner's sketch: a wordmark, one friendly assistant and one
 * promise. Everything below the first screen exists to back that promise up in three
 * lines and hand the visitor to the assistant itself on WhatsApp.
 */

const t = {
  es: {
    menu: "Menú",
    closeMenu: "Cerrar menú",
    navHow: "Cómo funciona",
    navSim: "Simulador",
    simTitle: "Crea el tuyo y míralo trabajar.",
    ctaSim: "Crea el tuyo",
    navTalk: "Habla con el asistente",
    navDocs: "Guía de uso",
    signIn: "Entrar",
    panel: "Mi panel",
    language: "Idioma",
    online: "en línea",
    greeting: (time: string) => `¡Hola! Son las ${time} y aquí sigo.`,
    mascot: "El asistente de ExpressAi",
    titleA: "Tu asistente ",
    titleB: " para tu negocio.",
    sub: "Atiende a tus clientes por WhatsApp, Instagram y teléfono mientras tú trabajas. O duermes.",
    cta: "Habla con él por WhatsApp",
    dayTitle: "Un día con tu asistente",
    day: [
      {
        time: "03:12",
        head: "Responde a tus clientes, también de madrugada.",
        body: "Por WhatsApp, Instagram y teléfono, con todo lo que tú le enseñas de tu negocio.",
      },
      {
        time: "13:40",
        head: "Vende, cobra y agenda sin que cojas el móvil.",
        body: "Toma pedidos de tu catálogo, envía el enlace de pago y reserva citas en tu calendario.",
      },
      {
        time: "21:30",
        head: "Y a ti te cuenta lo que importa.",
        body: "Pregúntale desde tu panel: te da el resumen del día, te recuerda cosas y envía los emails que apruebas.",
      },
    ],
    closeTitle: "Habla con él ahora.",
    closeSub: "Es el asistente de ExpressAi, en WhatsApp. Pregúntale qué haría por tu negocio.",
    closeCta: "Abrir WhatsApp",
    closeNote: "El acceso al panel es por invitación. Pídelo en el chat o en",
    rights: "Hecho en Benicàssim",
    privacy: "Privacidad",
    terms: "Términos",
    deletion: "Borrado de datos",
    createdBy: "Creado por",
  },
  en: {
    menu: "Menu",
    closeMenu: "Close menu",
    navHow: "How it works",
    navSim: "Simulator",
    simTitle: "Make yours and watch it work.",
    ctaSim: "Make yours",
    navTalk: "Talk to the assistant",
    navDocs: "User guide",
    signIn: "Sign in",
    panel: "My dashboard",
    language: "Language",
    online: "online",
    greeting: (time: string) => `Hi! It's ${time} and I'm still here.`,
    mascot: "The ExpressAi assistant",
    titleA: "Your ",
    titleB: " assistant for your business.",
    sub: "It serves your customers on WhatsApp, Instagram and the phone while you work. Or sleep.",
    cta: "Talk to it on WhatsApp",
    dayTitle: "A day with your assistant",
    day: [
      {
        time: "03:12",
        head: "Answers your customers, even at 3 a.m.",
        body: "On WhatsApp, Instagram and the phone, with everything you teach it about your business.",
      },
      {
        time: "13:40",
        head: "Sells, takes payment and books, phone in your pocket.",
        body: "Takes orders from your catalog, sends the payment link and books appointments in your calendar.",
      },
      {
        time: "21:30",
        head: "And tells you what matters.",
        body: "Ask it in your dashboard: it sums up your day, reminds you of things and sends the emails you approve.",
      },
    ],
    closeTitle: "Talk to it now.",
    closeSub: "It's the ExpressAi assistant, on WhatsApp. Ask it what it would do for your business.",
    closeCta: "Open WhatsApp",
    closeNote: "Dashboard access is by invitation. Ask for it in the chat or at",
    rights: "Made in Benicàssim",
    privacy: "Privacy",
    terms: "Terms",
    deletion: "Data deletion",
    createdBy: "Created by",
  },
  va: {
    menu: "Menú",
    closeMenu: "Tancar menú",
    navHow: "Com funciona",
    navSim: "Simulador",
    simTitle: "Crea el teu i mira'l treballar.",
    ctaSim: "Crea el teu",
    navTalk: "Parla amb l'assistent",
    navDocs: "Guia d'ús",
    signIn: "Entrar",
    panel: "El meu panell",
    language: "Idioma",
    online: "en línia",
    greeting: (time: string) => `Hola! Són les ${time} i ací estic.`,
    mascot: "L'assistent d'ExpressAi",
    titleA: "El teu assistent ",
    titleB: " per al teu negoci.",
    sub: "Atén els teus clients per WhatsApp, Instagram i telèfon mentre tu treballes. O dorms.",
    cta: "Parla-hi per WhatsApp",
    dayTitle: "Un dia amb el teu assistent",
    day: [
      {
        time: "03:12",
        head: "Respon als teus clients, també de matinada.",
        body: "Per WhatsApp, Instagram i telèfon, amb tot el que tu li ensenyes del teu negoci.",
      },
      {
        time: "13:40",
        head: "Ven, cobra i agenda sense que agafes el mòbil.",
        body: "Pren comandes del teu catàleg, envia l'enllaç de pagament i reserva cites al teu calendari.",
      },
      {
        time: "21:30",
        head: "I a tu et conta el que importa.",
        body: "Pregunta-li des del teu panell: et fa el resum del dia, et recorda coses i envia els correus que aproves.",
      },
    ],
    closeTitle: "Parla-hi ara.",
    closeSub: "És l'assistent d'ExpressAi, per WhatsApp. Pregunta-li què faria pel teu negoci.",
    closeCta: "Obrir WhatsApp",
    closeNote: "L'accés al panell és per invitació. Demana'l al xat o a",
    rights: "Fet a Benicàssim",
    privacy: "Privacitat",
    terms: "Termes",
    deletion: "Esborrat de dades",
    createdBy: "Creat per",
  },
};

const OPENER = {
  es: "¡Hola! Quiero ver cómo funciona ExpressAi.",
  en: "Hi! I'd like to see how ExpressAi works.",
  va: "Hola! Vull veure com funciona ExpressAi.",
};

const DOCS_URL = "https://docs.expressai.bot";
const LANG_NAMES: Record<Lang, string> = { es: "Español", en: "English", va: "Valencià" };
const LANG_ORDER: Lang[] = ["es", "en", "va"];

function WhatsAppGlyph({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" className={className} aria-hidden="true">
      <path d="M17.47 14.38c-.3-.15-1.76-.87-2.03-.97-.27-.1-.47-.15-.67.15-.2.3-.77.97-.94 1.16-.17.2-.35.22-.64.08-.3-.15-1.26-.47-2.4-1.48-.88-.79-1.48-1.76-1.65-2.06-.17-.3-.02-.46.13-.6.13-.14.3-.35.45-.52.15-.18.2-.3.3-.5.1-.2.05-.37-.03-.52-.07-.15-.67-1.61-.92-2.2-.24-.59-.49-.5-.67-.51h-.57c-.2 0-.52.07-.8.37-.27.3-1.04 1.02-1.04 2.48 0 1.46 1.07 2.88 1.21 3.07.15.2 2.1 3.2 5.08 4.49.71.3 1.26.49 1.7.63.71.22 1.36.19 1.87.12.57-.09 1.76-.72 2-1.41.25-.7.25-1.29.18-1.41-.08-.13-.28-.2-.57-.35M12.05 21.79h-.01a9.87 9.87 0 0 1-5.03-1.38l-.36-.21-3.74.98 1-3.65-.24-.37a9.86 9.86 0 0 1-1.51-5.26c0-5.45 4.44-9.89 9.89-9.89 2.64 0 5.12 1.03 6.99 2.9a9.83 9.83 0 0 1 2.89 7c0 5.45-4.44 9.88-9.88 9.88m8.41-18.3A11.82 11.82 0 0 0 12.05 0C5.5 0 .16 5.34.16 11.89c0 2.1.55 4.14 1.59 5.95L.06 24l6.3-1.65a11.88 11.88 0 0 0 5.69 1.45c6.55 0 11.89-5.34 11.89-11.9 0-3.17-1.24-6.16-3.48-8.41z" />
    </svg>
  );
}

/** Wordmark left, one "Menu" disclosure right — the sketch's header. */
function LandingHeader() {
  const { lang, setLang, supported, localeLink, localeSwitchHref } = useLanguage();
  const { data: session } = useSession();
  const s = pick(t, lang);
  const [open, setOpen] = useState(false);
  const panelId = useId();
  const wrapRef = useRef<HTMLDivElement>(null);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const panelBase = process.env.NEXT_PUBLIC_APP_URL ?? "";

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setOpen(false);
        buttonRef.current?.focus();
      }
    };
    const onDown = (e: PointerEvent) => {
      if (!wrapRef.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener("keydown", onKey);
    document.addEventListener("pointerdown", onDown);
    return () => {
      document.removeEventListener("keydown", onKey);
      document.removeEventListener("pointerdown", onDown);
    };
  }, [open]);

  const close = () => setOpen(false);
  const navWa = waMeHref(pick(OPENER, lang));
  const item =
    "block rounded-lg px-3 py-2.5 text-[15px] font-medium text-zinc-800 hover:bg-zinc-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] transition-colors";

  return (
    <header className="fixed inset-x-0 top-0 z-50 bg-white/90 backdrop-blur-md border-b border-zinc-200/70">
      <div ref={wrapRef} className="relative mx-auto flex h-16 max-w-6xl items-center justify-between px-5 md:px-8">
        <Link
          href={localeLink("/")}
          className="rounded-md text-[17px] font-extrabold tracking-[-0.02em] text-zinc-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
        >
          ExpressAi<span className="text-[#008236]">.bot</span>
        </Link>

        <button
          ref={buttonRef}
          type="button"
          onClick={() => setOpen((v) => !v)}
          aria-expanded={open}
          aria-controls={panelId}
          className="inline-flex items-center gap-2 rounded-full border border-zinc-200 px-4 py-2 text-sm font-semibold text-zinc-800 hover:border-zinc-300 hover:bg-zinc-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] transition-colors"
        >
          {open ? s.closeMenu : s.menu}
          <svg
            viewBox="0 0 24 24"
            className={`h-4 w-4 text-zinc-500 transition-transform duration-200 ${open ? "rotate-180" : ""}`}
            fill="none"
            stroke="currentColor"
            strokeWidth={2.2}
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <path d="M6 9l6 6 6-6" />
          </svg>
        </button>

        <div
          id={panelId}
          hidden={!open}
          className="menu-panel absolute right-3 top-[calc(100%+8px)] w-[min(20rem,calc(100vw-1.5rem))] rounded-2xl border border-zinc-200 bg-white p-2 shadow-[0_18px_40px_-12px_rgba(24,24,27,0.18)] md:right-8"
        >
          <nav aria-label={s.menu}>
            <a href={localeLink("/#how")} onClick={close} className={item}>
              {s.navHow}
            </a>
            <a href={localeLink("/#simulator")} onClick={close} className={item}>
              {s.navSim}
            </a>
            {navWa && (
              <a href={navWa} target="_blank" rel="noopener noreferrer" onClick={close} className={item}>
                {s.navTalk}
              </a>
            )}
            <a href={DOCS_URL} target="_blank" rel="noopener noreferrer" onClick={close} className={item}>
              {s.navDocs}
            </a>
            {session ? (
              <a href={`${panelBase}/`} onClick={close} className={item}>
                {s.panel}
              </a>
            ) : (
              <Link href="/auth/signin" onClick={close} className={item}>
                {s.signIn}
              </Link>
            )}
          </nav>
          <div className="mt-1 border-t border-zinc-100 px-3 pb-1 pt-3">
            <p className="text-xs font-medium text-zinc-500">{s.language}</p>
            <div className="mt-2 flex gap-1.5">
              {LANG_ORDER.filter((l) => supported.includes(l)).map((l) => {
                const href = localeSwitchHref(l);
                const active = l === lang;
                const cls = `rounded-full px-3 py-1.5 text-xs font-semibold transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] ${
                  active ? "bg-zinc-900 text-white" : "text-zinc-600 hover:bg-zinc-100"
                }`;
                return href ? (
                  <a
                    key={l}
                    href={href}
                    hrefLang={BCP47[l]}
                    aria-current={active ? "true" : undefined}
                    aria-label={LANG_NAMES[l]}
                    onClick={(e) => {
                      if (e.metaKey || e.ctrlKey || e.shiftKey || e.altKey || e.button !== 0) return;
                      e.preventDefault();
                      close();
                      setLang(l);
                    }}
                    className={cls}
                  >
                    {l.toUpperCase()}
                  </a>
                ) : (
                  <button
                    key={l}
                    type="button"
                    aria-current={active ? "true" : undefined}
                    aria-label={LANG_NAMES[l]}
                    onClick={() => {
                      close();
                      setLang(l);
                    }}
                    className={cls}
                  >
                    {l.toUpperCase()}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      </div>
    </header>
  );
}

/**
 * The assistant greets the visitor with their own clock: typing dots first, then the
 * line. The time is read after mount, so the server render only ever shows the dots.
 */
function Greeting() {
  const { lang } = useLanguage();
  const s = pick(t, lang);
  const [time, setTime] = useState<string | null>(null);
  const [typed, setTyped] = useState(false);

  useEffect(() => {
    const fmt = new Intl.DateTimeFormat(BCP47[lang], { hour: "2-digit", minute: "2-digit", hour12: false });
    const tick = () => setTime(fmt.format(new Date()));
    tick();
    const clock = setInterval(tick, 15_000);
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const typing = setTimeout(() => setTyped(true), reduced ? 0 : 1400);
    return () => {
      clearInterval(clock);
      clearTimeout(typing);
    };
  }, [lang]);

  const ready = typed && time !== null;

  return (
    <div className="greeting relative inline-flex min-h-[44px] items-center rounded-2xl rounded-bl-md border border-zinc-200 bg-white px-4 py-2.5 text-[15px] font-medium text-zinc-800">
      {ready ? (
        <span className="greeting-text">{s.greeting(time)}</span>
      ) : (
        <span className="flex items-center gap-1 py-1.5" aria-hidden="true">
          <span className="typing-dot" />
          <span className="typing-dot [animation-delay:160ms]" />
          <span className="typing-dot [animation-delay:320ms]" />
        </span>
      )}
    </div>
  );
}

function HomeContent() {
  const { lang, localeLink } = useLanguage();
  const s = pick(t, lang);
  const wa = waMeHref(pick(OPENER, lang));

  return (
    <div className="landing min-h-screen bg-white text-zinc-900">
      <LandingHeader />

      <main>
        {/* HERO: the sketch */}
        <section className="flex min-h-[100svh] flex-col items-center justify-center px-5 pb-14 pt-20 text-center sm:pt-24 md:pb-20">
          <p className="flex items-center gap-2 text-[15px] font-semibold tracking-[-0.01em] text-zinc-900">
            <span className="relative flex h-2.5 w-2.5" aria-hidden="true">
              <span className="online-ping absolute inset-0 rounded-full bg-[#25D366]" />
              <span className="relative h-2.5 w-2.5 rounded-full bg-[#25D366]" />
            </span>
            ExpressAi.bot
            <span className="font-normal text-zinc-500">· {s.online}</span>
          </p>

          <div className="relative mt-5 flex flex-col items-center sm:mt-4">
            <div className="sm:absolute sm:left-[74%] sm:top-1 sm:z-10 sm:whitespace-nowrap" aria-live="polite">
              <Greeting />
            </div>
            {/* The pet's viewBox now has 34 units of headroom above the body for hair (≈ 14% of its width),
                so the old top margins shrink by that much to keep the pet where it was. */}
            <AssistantMascot title={s.mascot} className="-mt-3 h-auto w-[168px] sm:mt-0.5 sm:w-[260px] md:-mt-0.5 md:w-[300px]" />
          </div>

          <h1 className="mt-5 max-w-[16ch] text-balance text-[2.25rem] font-extrabold leading-[1.02] tracking-[-0.035em] sm:text-6xl md:mt-8 md:text-7xl">
            {s.titleA}
            <span className="text-[#008236]">24/7</span>
            {s.titleB}
          </h1>
          <p className="mt-4 max-w-[34rem] text-pretty text-base leading-relaxed text-zinc-600 sm:mt-5 md:text-lg">
            {s.sub}
          </p>

          <div className="mt-6 flex flex-col items-center gap-2 sm:mt-8 sm:flex-row sm:gap-5">
            {wa && (
              <a
                href={wa}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-2.5 rounded-full bg-[#25D366] px-7 py-3.5 text-base font-semibold text-[#052e16] hover:bg-[#1ebe5d] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 transition-colors"
              >
                <WhatsAppGlyph className="h-5 w-5" />
                {s.cta}
              </a>
            )}
            <a
              href={localeLink("/#simulator")}
              className="rounded-md px-2 py-2 text-base font-medium text-zinc-600 underline decoration-zinc-300 underline-offset-4 hover:text-zinc-900 hover:decoration-zinc-500 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] transition-colors"
            >
              {s.ctaSim}
            </a>
          </div>
        </section>

        {/* A DAY WITH YOUR ASSISTANT: three promises, stamped like chat messages */}
        <section id="how" className="scroll-mt-20 border-t border-zinc-100 px-5 py-24 md:py-32">
          <div className="mx-auto max-w-3xl">
            <h2 className="text-3xl font-bold tracking-[-0.03em] md:text-4xl">{s.dayTitle}</h2>
            <ol className="mt-12 md:mt-16">
              {s.day.map((d) => (
                <li
                  key={d.time}
                  className="grid gap-2 border-t border-zinc-200 py-8 md:grid-cols-[7rem_1fr] md:gap-8 md:py-10"
                >
                  <span className="font-mono text-base font-medium tabular-nums text-[#008236] md:pt-1.5">{d.time}</span>
                  <div>
                    <p className="text-balance text-2xl font-semibold leading-snug tracking-[-0.02em] md:text-[1.75rem]">
                      {d.head}
                    </p>
                    <p className="mt-3 max-w-[60ch] text-pretty text-[17px] leading-relaxed text-zinc-600">{d.body}</p>
                  </div>
                </li>
              ))}
            </ol>
          </div>
        </section>

        {/* SIMULATOR: configure an assistant and watch it book an appointment */}
        <section id="simulator" className="scroll-mt-20 border-t border-zinc-100 bg-[#fafafa] px-5 py-24 md:py-32">
          <div className="mx-auto max-w-6xl">
            <h2 className="max-w-[18ch] text-balance text-4xl font-extrabold tracking-[-0.035em] md:text-5xl">{s.simTitle}</h2>
            <div className="mt-12 md:mt-16">
              <BotSimulator />
            </div>
          </div>
        </section>

        {/* CLOSE: meet the assistant itself */}
        <section id="contact" className="scroll-mt-20 bg-zinc-950 px-5 py-24 text-center text-zinc-100 md:py-32">
          <div className="mx-auto flex max-w-xl flex-col items-center">
            {/* Pulled up by the viewBox's hair headroom (34/240 of its width) so the gap above the pet
                is what it was before the headroom. */}
            <AssistantMascot className="-mt-4 h-auto w-28 md:-mt-[18px] md:w-32" />
            <h2 className="mt-8 text-4xl font-extrabold tracking-[-0.035em] md:text-5xl">{s.closeTitle}</h2>
            <p className="mt-4 text-pretty text-[17px] leading-relaxed text-zinc-400">{s.closeSub}</p>
            {wa && (
              <a
                href={wa}
                target="_blank"
                rel="noopener noreferrer"
                className="mt-9 inline-flex items-center gap-2.5 rounded-full bg-[#25D366] px-7 py-3.5 text-base font-semibold text-[#052e16] hover:bg-[#1ebe5d] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 focus-visible:ring-offset-zinc-950 transition-colors"
              >
                <WhatsAppGlyph className="h-5 w-5" />
                {s.closeCta}
              </a>
            )}
            {CONTACT_EMAIL && (
              <p className="mt-6 text-sm text-zinc-400">
                {s.closeNote}{" "}
                <a
                  href={`mailto:${CONTACT_EMAIL}`}
                  className="font-medium text-zinc-200 underline decoration-zinc-600 underline-offset-4 hover:decoration-zinc-300"
                >
                  {CONTACT_EMAIL}
                </a>
              </p>
            )}
          </div>
        </section>
      </main>

      <footer className="bg-zinc-950 px-5 pb-10 text-sm text-zinc-400">
        <div className="mx-auto flex max-w-6xl flex-col items-center gap-4 border-t border-zinc-800 pt-8 md:flex-row md:justify-between">
          <p>
            &copy; {new Date().getFullYear()} ExpressAi · {s.rights}
          </p>
          <nav className="flex flex-wrap items-center justify-center gap-x-5 gap-y-2">
            <Link href={localeLink("/privacy-policy")} className="hover:text-zinc-100 transition-colors">
              {s.privacy}
            </Link>
            <Link href={localeLink("/terms-of-service")} className="hover:text-zinc-100 transition-colors">
              {s.terms}
            </Link>
            <Link href={localeLink("/data-deletion")} className="hover:text-zinc-100 transition-colors">
              {s.deletion}
            </Link>
            <a
              href="https://www.instagram.com/expressai.bot/"
              target="_blank"
              rel="noopener noreferrer"
              className="hover:text-zinc-100 transition-colors"
            >
              Instagram
            </a>
            {OPERATOR_NAME && (
              <span>
                {s.createdBy} <span className="text-zinc-300">{OPERATOR_NAME}</span>
              </span>
            )}
          </nav>
        </div>
      </footer>

      <CookieConsent />

      <style>{`
        .landing ::selection { background: #bbf7d0; color: #052e16; }
        .landing #contact ::selection, .landing footer ::selection { background: #166534; color: #f0fdf4; }

        .mascot-body { animation: mascot-float 4.6s cubic-bezier(.45,0,.55,1) infinite; }
        .mascot-shadow { transform-box: fill-box; transform-origin: center; animation: mascot-shadow 4.6s cubic-bezier(.45,0,.55,1) infinite; }
        .mascot-eyes { transform-box: fill-box; transform-origin: center; animation: mascot-blink 5.4s infinite; }
        @keyframes mascot-float { 0%,100% { transform: translateY(0); } 50% { transform: translateY(-7px); } }
        @keyframes mascot-shadow { 0%,100% { transform: scaleX(1); opacity: .07; } 50% { transform: scaleX(.88); opacity: .045; } }
        @keyframes mascot-blink { 0%,93%,97%,100% { transform: scaleY(1); } 95% { transform: scaleY(.08); } }

        .typing-dot { width: 7px; height: 7px; border-radius: 9999px; background: #a1a1aa; animation: typing 1.1s ease-in-out infinite; }
        @keyframes typing { 0%,60%,100% { transform: translateY(0); opacity: .5; } 30% { transform: translateY(-3px); opacity: 1; } }
        .greeting-text { animation: greeting-in .5s cubic-bezier(.16,1,.3,1); }
        @keyframes greeting-in { from { opacity: 0; filter: blur(4px); } to { opacity: 1; filter: blur(0); } }

        .sim-in { animation: sim-in .35s cubic-bezier(.16,1,.3,1); }
        @keyframes sim-in { from { opacity: 0; transform: translateY(6px); } to { opacity: 1; transform: translateY(0); } }
        .sim-pop { animation: sim-pop .5s cubic-bezier(.16,1,.3,1); }
        @keyframes sim-pop { from { opacity: 0; transform: translateY(10px) scale(.97); filter: blur(3px); } to { opacity: 1; transform: none; filter: blur(0); } }
        .sim-spin { animation: sim-spin .8s linear infinite; }
        @keyframes sim-spin { to { transform: rotate(360deg); } }

        .online-ping { animation: online-ping 2.4s cubic-bezier(0,0,.2,1) infinite; }
        @keyframes online-ping { 0% { transform: scale(1); opacity: .6; } 75%,100% { transform: scale(2.4); opacity: 0; } }

        .menu-panel:not([hidden]) { animation: menu-in .18s cubic-bezier(.16,1,.3,1); }
        @keyframes menu-in { from { opacity: 0; transform: translateY(-4px); } to { opacity: 1; transform: translateY(0); } }

        @media (prefers-reduced-motion: reduce) {
          .mascot-body, .mascot-shadow, .mascot-eyes, .typing-dot, .greeting-text, .online-ping, .menu-panel:not([hidden]), .sim-in, .sim-pop, .sim-spin { animation: none; }
          .online-ping { display: none; }
        }
      `}</style>
    </div>
  );
}

export default function Home({ initialLang }: { initialLang?: Lang }) {
  return (
    <LanguageProvider initialLang={initialLang} localeRouted>
      <HomeContent />
    </LanguageProvider>
  );
}
