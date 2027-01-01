"use client";

import Link from "next/link";
import { useEffect, useId, useRef, useState } from "react";
import { useSession } from "next-auth/react";
import CookieConsent from "@/components/CookieConsent";
import CurrentYear from "@/components/CurrentYear";
import AssistantMascot from "@/components/landing/AssistantMascot";
import BotSimulator from "@/components/landing/BotSimulator";
import StartOnWhatsApp from "@/components/landing/StartOnWhatsApp";
import { Snow, useChristmas } from "@/components/landing/Christmas";
import { waMeHref } from "@/components/WhatsAppFab";
import { LanguageProvider, useLanguage, pick, type Lang } from "@/lib/language-context";
import { BCP47 } from "@/lib/locale-routes";
import { CONTACT_EMAIL, OPERATOR_NAME, SOURCE_URL, UPSTREAM_SOURCE_URL } from "@/lib/operator-info";

/*
 * The landing is the owner's sketch: a wordmark, one friendly assistant and one
 * promise. Below the first screen: WhatsApp as the first-class channel (the other
 * integrations and what comes next sit beside it), a day with the assistant, the
 * simulator, the open-source case, and a hand-off to the assistant itself on WhatsApp.
 *
 * Keep the channel lists honest: "Also connects to" names only what ships, and the
 * "Coming next" row is the only place an unbuilt channel (Slack) may appear.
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
    navOpen: "Código abierto",
    titleA: "El asistente ",
    titleB: " de tu negocio en WhatsApp.",
    sub: "Hecho para empresas, con WhatsApp en el centro: atiende a tus clientes, vende, cobra y agenda mientras tú trabajas. Y es código abierto.",
    ctaSource: "Código abierto en GitHub",
    chEyebrow: "B2B · WhatsApp primero",
    chTitle: "Hecho para WhatsApp. No añadido después.",
    chSub:
      "Tus clientes ya escriben a tu negocio por WhatsApp. Ahí es donde el asistente trabaja mejor, con todo lo que ofrece la plataforma de WhatsApp Business.",
    chCore: "El canal principal",
    chWa: [
      "Responde 24/7 con lo que tú le enseñas",
      "Toma pedidos de tu catálogo de WhatsApp",
      "Envía el enlace de pago en el chat",
      "Reserva citas en tu calendario",
      "Contesta las llamadas de WhatsApp",
      "Convive con la app WhatsApp Business en el mismo número",
    ],
    chAlso: "También se conecta con",
    chAlsoItems: ["Instagram", "Gmail", "Google Calendar", "Stripe", "Chat de tu web", "Webhooks y API"],
    chNext: "Próximamente",
    chNextItems: ["Slack", "Más canales"],
    osEyebrow: "Código abierto · AGPL-3.0",
    osTitle: "Código abierto. Tú decides dónde corre.",
    osSub:
      "Toda la plataforma (el panel, el motor de WhatsApp y el agente de voz) es pública bajo AGPL-3.0. Léela, ejecútala, cámbiala.",
    osCards: [
      { head: "Instálalo en tu servidor", body: "Tus servidores, tus datos. Rellenas el .env y arrancas con un comando.", code: "docker compose up -d --build" },
      { head: "Tus claves, tu servidor", body: "Si lo alojas tú, las llamadas de IA van con tus claves de Anthropic, OpenAI y Gemini, sin intermediarios." },
      { head: "O úsalo aquí, alojado", body: "¿Prefieres no mantener servidores? El mismo código, sin instalar nada." },
    ],
    osCta: "Ver en GitHub",
    osGuide: "Guía de autoalojamiento",
    osNote: "El autoalojamiento es sin garantía de servicio ni soporte de pago.",
    footerSource: "Código fuente (AGPL-3.0)",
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
    navOpen: "Open source",
    titleA: "Your business's ",
    titleB: " assistant on WhatsApp.",
    sub: "Built for businesses, with WhatsApp first-class: it serves your customers, sells, takes payment and books while you work. And it's open source.",
    ctaSource: "Open source on GitHub",
    chEyebrow: "B2B · WhatsApp first",
    chTitle: "Built for WhatsApp, not bolted on.",
    chSub:
      "Your customers already message your business on WhatsApp. That's where the assistant does its best work, with everything the WhatsApp Business Platform offers.",
    chCore: "The main channel",
    chWa: [
      "Answers 24/7 with what you teach it",
      "Takes orders from your WhatsApp catalog",
      "Sends the payment link in the chat",
      "Books appointments in your calendar",
      "Answers WhatsApp voice calls",
      "Works alongside the WhatsApp Business app on the same number",
    ],
    chAlso: "Also connects to",
    chAlsoItems: ["Instagram", "Gmail", "Google Calendar", "Stripe", "Your website chat", "Webhooks & API"],
    chNext: "Coming next",
    chNextItems: ["Slack", "More channels"],
    osEyebrow: "Open source · AGPL-3.0",
    osTitle: "Open source. You decide where it runs.",
    osSub:
      "The whole platform (dashboard, WhatsApp engine and voice agent) is public under AGPL-3.0. Read it, run it, change it.",
    osCards: [
      { head: "Self-host it", body: "Your servers, your data. Fill in .env, then start it with one command.", code: "docker compose up -d --build" },
      { head: "Your keys, your server", body: "When you host it yourself, AI calls run on your own Anthropic, OpenAI and Gemini keys, no middleman." },
      { head: "Or use it here, hosted", body: "Rather not run servers? The same code, nothing to install." },
    ],
    osCta: "View on GitHub",
    osGuide: "Self-hosting guide",
    osNote: "Self-hosting is best effort: no service-level promise, no paid support.",
    footerSource: "Source code (AGPL-3.0)",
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
    navOpen: "Codi obert",
    titleA: "L'assistent ",
    titleB: " del teu negoci en WhatsApp.",
    sub: "Fet per a empreses, amb WhatsApp al centre: atén els teus clients, ven, cobra i agenda mentre tu treballes. I és codi obert.",
    ctaSource: "Codi obert a GitHub",
    chEyebrow: "B2B · WhatsApp primer",
    chTitle: "Fet per a WhatsApp. No afegit després.",
    chSub:
      "Els teus clients ja escriuen al teu negoci per WhatsApp. Allí és on l'assistent treballa millor, amb tot el que ofereix la plataforma de WhatsApp Business.",
    chCore: "El canal principal",
    chWa: [
      "Respon 24/7 amb el que tu li ensenyes",
      "Pren comandes del teu catàleg de WhatsApp",
      "Envia l'enllaç de pagament al xat",
      "Reserva cites al teu calendari",
      "Contesta les telefonades de WhatsApp",
      "Conviu amb l'app WhatsApp Business al mateix número",
    ],
    chAlso: "També es connecta amb",
    chAlsoItems: ["Instagram", "Gmail", "Google Calendar", "Stripe", "Xat del teu web", "Webhooks i API"],
    chNext: "Pròximament",
    chNextItems: ["Slack", "Més canals"],
    osEyebrow: "Codi obert · AGPL-3.0",
    osTitle: "Codi obert. Tu decideixes on funciona.",
    osSub:
      "Tota la plataforma (el panell, el motor de WhatsApp i l'agent de veu) és pública sota AGPL-3.0. Llig-la, executa-la, canvia-la.",
    osCards: [
      { head: "Instal·la'l al teu servidor", body: "Els teus servidors, les teues dades. Omplis el .env i arranques amb un comandament.", code: "docker compose up -d --build" },
      { head: "Les teues claus, el teu servidor", body: "Si l'allotges tu, les crides d'IA van amb les teues claus d'Anthropic, OpenAI i Gemini, sense intermediaris." },
      { head: "O usa'l ací, allotjat", body: "Prefereixes no mantindre servidors? El mateix codi, sense instal·lar res." },
    ],
    osCta: "Veure a GitHub",
    osGuide: "Guia d'autoallotjament",
    osNote: "L'autoallotjament és sense garantia de servei ni suport de pagament.",
    footerSource: "Codi font (AGPL-3.0)",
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
/** The self-hosting guide exists at this path only in the upstream repository; a fork may move it. */
const SELF_HOST_URL =
  SOURCE_URL === UPSTREAM_SOURCE_URL ? `${UPSTREAM_SOURCE_URL}/blob/main/docs/self-hosting/quickstart.md` : null;
const LANG_NAMES: Record<Lang, string> = { es: "Español", en: "English", va: "Valencià" };
const LANG_ORDER: Lang[] = ["es", "en", "va"];

function WhatsAppGlyph({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" className={className} aria-hidden="true">
      <path d="M17.47 14.38c-.3-.15-1.76-.87-2.03-.97-.27-.1-.47-.15-.67.15-.2.3-.77.97-.94 1.16-.17.2-.35.22-.64.08-.3-.15-1.26-.47-2.4-1.48-.88-.79-1.48-1.76-1.65-2.06-.17-.3-.02-.46.13-.6.13-.14.3-.35.45-.52.15-.18.2-.3.3-.5.1-.2.05-.37-.03-.52-.07-.15-.67-1.61-.92-2.2-.24-.59-.49-.5-.67-.51h-.57c-.2 0-.52.07-.8.37-.27.3-1.04 1.02-1.04 2.48 0 1.46 1.07 2.88 1.21 3.07.15.2 2.1 3.2 5.08 4.49.71.3 1.26.49 1.7.63.71.22 1.36.19 1.87.12.57-.09 1.76-.72 2-1.41.25-.7.25-1.29.18-1.41-.08-.13-.28-.2-.57-.35M12.05 21.79h-.01a9.87 9.87 0 0 1-5.03-1.38l-.36-.21-3.74.98 1-3.65-.24-.37a9.86 9.86 0 0 1-1.51-5.26c0-5.45 4.44-9.89 9.89-9.89 2.64 0 5.12 1.03 6.99 2.9a9.83 9.83 0 0 1 2.89 7c0 5.45-4.44 9.88-9.88 9.88m8.41-18.3A11.82 11.82 0 0 0 12.05 0C5.5 0 .16 5.34.16 11.89c0 2.1.55 4.14 1.59 5.95L.06 24l6.3-1.65a11.88 11.88 0 0 0 5.69 1.45c6.55 0 11.89-5.34 11.89-11.9 0-3.17-1.24-6.16-3.48-8.41z" />
    </svg>
  );
}

function GitHubGlyph({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" className={className} aria-hidden="true">
      <path d="M12 .3a12 12 0 0 0-3.8 23.38c.6.12.83-.26.83-.57L9 21.07c-3.34.72-4.04-1.61-4.04-1.61-.55-1.39-1.34-1.76-1.34-1.76-1.08-.74.09-.73.09-.73 1.2.09 1.83 1.24 1.83 1.24 1.07 1.83 2.81 1.3 3.5 1 .1-.78.42-1.31.76-1.61-2.67-.3-5.47-1.33-5.47-5.93 0-1.31.47-2.38 1.24-3.22-.14-.3-.54-1.52.1-3.18 0 0 1-.32 3.3 1.23a11.5 11.5 0 0 1 6 0c2.28-1.55 3.29-1.23 3.29-1.23.64 1.66.24 2.88.12 3.18a4.65 4.65 0 0 1 1.23 3.22c0 4.61-2.8 5.63-5.48 5.92.42.36.81 1.1.81 2.22l-.01 3.29c0 .31.2.69.82.57A12 12 0 0 0 12 .3" />
    </svg>
  );
}

function CheckGlyph({ className }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={2.6}
      strokeLinecap="round"
      strokeLinejoin="round"
      className={className}
      aria-hidden="true"
    >
      <path d="M5 12.5l4.5 4.5L19 7.5" />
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
            <a href={localeLink("/#open-source")} onClick={close} className={item}>
              {s.navOpen}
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
  const christmas = useChristmas();

  return (
    <div className="landing min-h-screen bg-white text-zinc-900">
      <LandingHeader />

      <main>
        {/* HERO: the sketch */}
        <section className="flex min-h-[100svh] overflow-x-clip flex-col items-center justify-center px-5 pb-14 pt-20 text-center sm:pt-24 md:pb-20">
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
            <AssistantMascot title={s.mascot} santaHat={christmas} className={`${christmas ? "mt-2" : "-mt-3"} h-auto w-[140px] sm:mt-0.5 sm:w-[170px] md:w-[180px]`} />
            {christmas && <Snow />}
          </div>

          <h1 className="mt-5 max-w-[16ch] text-balance text-[2.25rem] font-extrabold leading-[1.02] tracking-[-0.035em] sm:text-5xl md:text-6xl">
            {s.titleA}
            <span className="text-[#008236]">24/7</span>
            {s.titleB}
          </h1>
          <p className="mt-4 max-w-[34rem] text-pretty text-base leading-relaxed text-zinc-600 sm:mt-5 md:text-lg">
            {s.sub}
          </p>

          <div className="mt-6 flex w-full flex-col items-center">
            <StartOnWhatsApp
              fallback={
                wa && (
                  <a
                    href={wa}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="inline-flex items-center gap-2.5 rounded-full bg-[#25D366] px-7 py-3.5 text-base font-semibold text-[#052e16] hover:bg-[#1ebe5d] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 transition-colors"
                  >
                    <WhatsAppGlyph className="h-5 w-5" />
                    {s.cta}
                  </a>
                )
              }
            />
          </div>
          <div className="mt-5 flex flex-col items-center gap-2 sm:flex-row sm:gap-5">
            <a
              href={SOURCE_URL}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-2.5 rounded-full border border-zinc-200 px-6 py-3.5 text-base font-semibold text-zinc-800 hover:border-zinc-300 hover:bg-zinc-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 transition-colors"
            >
              <GitHubGlyph className="h-5 w-5" />
              {s.ctaSource}
            </a>
          </div>
          <a
            href={localeLink("/#simulator")}
            className="mt-4 rounded-md px-2 py-1 text-[15px] font-medium text-zinc-500 underline decoration-zinc-300 underline-offset-4 hover:text-zinc-900 hover:decoration-zinc-500 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] transition-colors"
          >
            {s.ctaSim}
          </a>
        </section>

        {/* WHATSAPP FIRST: the main channel, what else it connects to, and what comes next */}
        <section id="channels" className="scroll-mt-20 border-t border-zinc-100 px-5 py-24 md:py-32">
          <div className="mx-auto max-w-6xl">
            <p className="font-mono text-sm font-medium text-[#008236]">{s.chEyebrow}</p>
            <h2 className="mt-3 max-w-[20ch] text-balance text-4xl font-extrabold tracking-[-0.035em] md:text-5xl">
              {s.chTitle}
            </h2>
            <p className="mt-5 max-w-[60ch] text-pretty text-[17px] leading-relaxed text-zinc-600">{s.chSub}</p>

            <div className="mt-12 grid gap-5 md:mt-16 md:grid-cols-[1.35fr_1fr]">
              <div className="rounded-2xl border-2 border-[#25D366] bg-white p-6 md:p-8">
                <div className="flex items-center gap-3">
                  <span className="flex h-11 w-11 items-center justify-center rounded-xl bg-[#25D366] text-[#052e16]">
                    <WhatsAppGlyph className="h-6 w-6" />
                  </span>
                  <div>
                    <p className="text-xl font-bold tracking-[-0.02em]">WhatsApp</p>
                    <p className="text-sm font-medium text-[#008236]">{s.chCore}</p>
                  </div>
                </div>
                <ul className="mt-7 grid gap-x-6 gap-y-3.5 sm:grid-cols-2">
                  {s.chWa.map((line) => (
                    <li key={line} className="flex gap-2.5 text-[15px] leading-snug text-zinc-800">
                      <CheckGlyph className="mt-0.5 h-4 w-4 flex-none text-[#008236]" />
                      {line}
                    </li>
                  ))}
                </ul>
              </div>

              <div className="flex flex-col gap-5">
                <div className="rounded-2xl border border-zinc-200 p-6">
                  <p className="text-sm font-semibold text-zinc-900">{s.chAlso}</p>
                  <ul className="mt-4 flex flex-wrap gap-2">
                    {s.chAlsoItems.map((name) => (
                      <li
                        key={name}
                        className="rounded-full border border-zinc-200 bg-zinc-50 px-3.5 py-1.5 text-sm font-medium text-zinc-700"
                      >
                        {name}
                      </li>
                    ))}
                  </ul>
                </div>
                <div className="rounded-2xl border border-dashed border-zinc-300 p-6">
                  <p className="text-sm font-semibold text-zinc-900">{s.chNext}</p>
                  <ul className="mt-4 flex flex-wrap gap-2">
                    {s.chNextItems.map((name) => (
                      <li
                        key={name}
                        className="rounded-full border border-dashed border-zinc-300 px-3.5 py-1.5 text-sm font-medium text-zinc-500"
                      >
                        {name}
                      </li>
                    ))}
                  </ul>
                </div>
              </div>
            </div>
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

        {/* OPEN SOURCE: read it, run it yourself, or use this instance */}
        <section id="open-source" className="scroll-mt-20 border-t border-zinc-100 px-5 py-24 md:py-32">
          <div className="mx-auto max-w-6xl">
            <p className="font-mono text-sm font-medium text-[#008236]">{s.osEyebrow}</p>
            <h2 className="mt-3 max-w-[20ch] text-balance text-4xl font-extrabold tracking-[-0.035em] md:text-5xl">
              {s.osTitle}
            </h2>
            <p className="mt-5 max-w-[60ch] text-pretty text-[17px] leading-relaxed text-zinc-600">{s.osSub}</p>

            <ul className="mt-12 grid gap-5 md:mt-16 md:grid-cols-3">
              {s.osCards.map((c) => (
                <li key={c.head} className="flex min-w-0 flex-col rounded-2xl border border-zinc-200 p-6">
                  <p className="text-lg font-semibold tracking-[-0.015em]">{c.head}</p>
                  <p className="mt-2 text-pretty text-[15px] leading-relaxed text-zinc-600">{c.body}</p>
                  {"code" in c && c.code && (
                    <code className="mt-5 block overflow-x-auto whitespace-nowrap rounded-lg bg-zinc-950 px-4 py-3 font-mono text-[13px] text-zinc-100">
                      <span className="select-none text-zinc-500">$ </span>
                      {c.code}
                    </code>
                  )}
                </li>
              ))}
            </ul>

            <div className="mt-10 flex flex-col items-start gap-3 sm:flex-row sm:items-center sm:gap-6">
              <a
                href={SOURCE_URL}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-2.5 rounded-full bg-zinc-900 px-6 py-3 text-base font-semibold text-white hover:bg-zinc-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 transition-colors"
              >
                <GitHubGlyph className="h-5 w-5" />
                {s.osCta}
              </a>
              {SELF_HOST_URL && (
                <a
                  href={SELF_HOST_URL}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="rounded-md px-1 py-1 text-base font-medium text-zinc-600 underline decoration-zinc-300 underline-offset-4 hover:text-zinc-900 hover:decoration-zinc-500 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] transition-colors"
                >
                  {s.osGuide}
                </a>
              )}
            </div>
            <p className="mt-6 text-sm text-zinc-500">{s.osNote}</p>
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
            &copy; <CurrentYear /> ExpressAi · {s.rights}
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
              href={SOURCE_URL}
              target="_blank"
              rel="noopener noreferrer"
              className="hover:text-zinc-100 transition-colors"
            >
              {s.footerSource}
            </a>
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

        .snow-fall { animation: snow-fall linear infinite; }
        @keyframes snow-fall { 0% { transform: translateY(0); opacity: 0; } 10%,85% { opacity: 1; } 100% { transform: translateY(100%); opacity: 0; } }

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
          .mascot-body, .mascot-shadow, .mascot-eyes, .typing-dot, .greeting-text, .online-ping, .menu-panel:not([hidden]), .sim-in, .sim-pop, .sim-spin, .snow-fall { animation: none; }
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
