"use client";

import { useEffect, useId, useMemo, useRef, useState } from "react";
import AssistantMascot from "@/components/landing/AssistantMascot";
import {
  PET_COLORS,
  PET_GLASSES,
  PET_HAIRS,
  PET_HAIR_COLORS,
  mascotPropsOf,
  type PetColorId,
  type PetGlassesId,
  type PetHairColorId,
  type PetHairId,
} from "@/lib/assistant-pets";
import { waMeHref } from "@/components/WhatsAppFab";
import { useLanguage, pick } from "@/lib/language-context";
import { BCP47 } from "@/lib/locale-routes";

/*
 * A scripted, on-page simulation of a booking: the visitor picks the assistant's colour,
 * describes their business, and watches a customer book an appointment that lands in
 * the business's Google Calendar. Nothing leaves the browser and no model is called;
 * the business type is guessed from the description by keyword, and the panel is
 * labelled as a simulation. Every step it shows is something the product does:
 * check_calendar for free slots, book_appointment mirrored to the bot's chosen calendar,
 * and the day-before appointment reminder.
 */

type L3<T = string> = { es: T; en: T; va: T };

const COLORS = PET_COLORS;

const SIM_PILL =
  "block rounded-full border border-zinc-200 px-3.5 py-1.5 text-sm text-zinc-700 transition-colors hover:border-zinc-300 peer-checked:border-zinc-900 peer-checked:bg-zinc-900 peer-checked:text-white peer-focus-visible:ring-2 peer-focus-visible:ring-[#25D366] peer-focus-visible:ring-offset-2";

type Kind = "beauty" | "health" | "restaurant" | "fitness" | "realestate" | "auto" | "generic";

/** Matched against the description lower-cased and stripped of accents, in this order. */
const KEYWORDS: [Kind, RegExp][] = [
  ["beauty", /pelu|perruqu|barber|estetic|\bunas\b|manicur|salon|\bspa\b|masaj|massat|massag|hair|nail|beauty|bellez|bellesa|maquill|depila|tatua|tattoo/],
  ["health", /clinic|dent|fisio|physio|medic|doctor|psicolog|psycholog|nutri|podolog|optic|veterin|\bvet\b|salud|salut|health|terap|therap|osteo/],
  ["restaurant", /restaur|\bbar\b|cafe|cafet|pizz|comida|menjar|tapas|sushi|cocina|cuina|food|brunch|tabern|arroc|arros|paella|asador|burger|kitchen/],
  ["fitness", /gimnas|\bgym\b|yoga|pilates|crossfit|entrenad|trainer|fitness|boxeo|padel|danza|dansa|dance|ballet|natacion|swim/],
  ["realestate", /inmobil|immobil|\bpisos?\b|alquiler|lloguer|real estate|estate agen|apartment|vivienda|habitatge|property|propert/],
  ["auto", /taller|\bcoches?\b|cotxe|\bcars?\b|mecanic|mechanic|\bitv\b|neumatic|\bmotos?\b|garage|garatge|lavado/],
];

function detectKind(description: string): Kind {
  const text = description.toLowerCase().normalize("NFD").replace(/[̀-ͯ]/g, "");
  for (const [kind, re] of KEYWORDS) if (re.test(text)) return kind;
  return "generic";
}

type Scenario = {
  label: L3;
  ask: L3;
  service: L3;
  slots: [string, string, string];
  pick: number;
  minutes: number;
  customer: string;
};

const SCENARIOS: Record<Kind, Scenario> = {
  beauty: {
    label: { es: "Peluquería y estética", en: "Beauty salon", va: "Perruqueria i estètica" },
    ask: {
      es: "Hola, ¿tenéis hueco mañana por la tarde para cortarme el pelo?",
      en: "Hi, do you have anything tomorrow afternoon for a haircut?",
      va: "Hola, teniu forat demà de vesprada per a tallar-me els cabells?",
    },
    service: { es: "corte y peinado", en: "cut and style", va: "tall i pentinat" },
    slots: ["17:00", "17:30", "18:30"],
    pick: 1,
    minutes: 45,
    customer: "Laura",
  },
  health: {
    label: { es: "Clínica", en: "Clinic", va: "Clínica" },
    ask: {
      es: "Buenas, quería pedir cita para una revisión. ¿Podría ser mañana por la mañana?",
      en: "Hello, I'd like to book a check-up. Could it be tomorrow morning?",
      va: "Bones, volia demanar cita per a una revisió. Podria ser demà de matí?",
    },
    service: { es: "revisión", en: "check-up", va: "revisió" },
    slots: ["09:30", "11:00", "12:30"],
    pick: 1,
    minutes: 30,
    customer: "Marc",
  },
  restaurant: {
    label: { es: "Restaurante", en: "Restaurant", va: "Restaurant" },
    ask: {
      es: "Hola, ¿tenéis mesa para 4 mañana por la noche?",
      en: "Hi, do you have a table for 4 tomorrow night?",
      va: "Hola, teniu taula per a 4 demà de nit?",
    },
    service: { es: "mesa para 4", en: "table for 4", va: "taula per a 4" },
    slots: ["20:30", "21:00", "22:00"],
    pick: 1,
    minutes: 90,
    customer: "Carla",
  },
  fitness: {
    label: { es: "Gimnasio y clases", en: "Gym & classes", va: "Gimnàs i classes" },
    ask: {
      es: "Hola, me gustaría hacer una clase de prueba. ¿Mañana se puede?",
      en: "Hi, I'd like to try a trial class. Is tomorrow possible?",
      va: "Hola, m'agradaria fer una classe de prova. Demà es pot?",
    },
    service: { es: "clase de prueba", en: "trial class", va: "classe de prova" },
    slots: ["08:00", "18:00", "19:30"],
    pick: 2,
    minutes: 60,
    customer: "Andrea",
  },
  realestate: {
    label: { es: "Inmobiliaria", en: "Estate agency", va: "Immobiliària" },
    ask: {
      es: "Hola, me interesa el piso de la calle Mayor. ¿Puedo verlo mañana?",
      en: "Hi, I'm interested in the flat on High Street. Can I see it tomorrow?",
      va: "Hola, m'interessa el pis del carrer Major. El puc veure demà?",
    },
    service: { es: "visita al piso de la calle Mayor", en: "viewing of the High Street flat", va: "visita al pis del carrer Major" },
    slots: ["10:00", "12:00", "17:30"],
    pick: 1,
    minutes: 30,
    customer: "Javier",
  },
  auto: {
    label: { es: "Taller", en: "Car workshop", va: "Taller" },
    ask: {
      es: "Hola, el coche me hace un ruido al frenar. ¿Me lo podéis mirar mañana?",
      en: "Hi, my car makes a noise when I brake. Could you look at it tomorrow?",
      va: "Hola, el cotxe em fa un soroll en frenar. Me'l podeu mirar demà?",
    },
    service: { es: "revisión de frenos", en: "brake check", va: "revisió de frens" },
    slots: ["08:30", "10:00", "16:00"],
    pick: 0,
    minutes: 60,
    customer: "Pablo",
  },
  generic: {
    label: { es: "Tu negocio", en: "Your business", va: "El teu negoci" },
    ask: {
      es: "Hola, me gustaría hablar con vosotros sobre lo que ofrecéis. ¿Podemos quedar mañana?",
      en: "Hi, I'd like to talk to you about what you offer. Could we meet tomorrow?",
      va: "Hola, m'agradaria parlar amb vosaltres del que oferiu. Podem quedar demà?",
    },
    service: { es: "reunión informativa", en: "intro meeting", va: "reunió informativa" },
    slots: ["10:00", "13:00", "17:00"],
    pick: 1,
    minutes: 30,
    customer: "Sara",
  },
};

const fill = (tpl: string, vars: Record<string, string>) => tpl.replace(/\{(\w+)\}/g, (_, k) => vars[k] ?? "");

const COPY = {
  es: {
    sub: "Elige su color, cuéntale a qué se dedica tu negocio y pulsa Simular.",
    color: "Color",
    hair: "Pelo",
    hairColor: "Color de pelo",
    glasses: "Gafas",
    none: "Ninguno",
    business: "Tu negocio",
    placeholder: "Ej.: Peluquería en Castellón. Abrimos de 9 a 20 y hacemos cortes, color y mechas.",
    ideas: "Ideas",
    examples: ["Peluquería en Benicàssim", "Clínica dental", "Restaurante de arroces", "Estudio de pilates", "Inmobiliaria", "Taller mecánico"],
    simulate: "Simular",
    running: "Simulando…",
    again: "Simular otra vez",
    needText: "Escribe una línea sobre tu negocio para empezar.",
    assistant: "Tu asistente",
    online: "en línea",
    badge: "Simulación",
    trainedOn: "Aprendido de tu descripción",
    empty: "Tu asistente aparecerá aquí.",
    offer: "¡Hola! Sí, mañana tenemos hueco a las {s0}, {s1} y {s2}. ¿Cuál te va mejor?",
    pickMsg: "A las {time}, perfecto. Soy {name}.",
    confirm: "Hecho, {name}: {service} mañana, {date}, a las {time}. Te escribiré el día antes para recordártelo.",
    checking: "Consultando tu Google Calendar…",
    checked: "Google Calendar consultado: 3 huecos libres",
    eventHead: "Cita creada en tu Google Calendar",
    calendarName: "Calendario de tu negocio",
    synced: "Sincronizado",
    reminder: "Recordatorio programado para {name}, el día antes",
    owner: "La verás en tu calendario y en tu panel",
    adviceTitle: "Para hacerlo real, conecta tu Google Calendar.",
    advice: [
      "Lo conectas en un clic desde Ajustes → Integraciones y eliges qué calendario usa.",
      "El asistente solo ofrece huecos libres de ese calendario.",
      "Cada cita confirmada se apunta ahí sola, y el cliente recibe su recordatorio.",
    ],
    want: "Quiero este asistente",
    wantMsg: "¡Hola! He probado el simulador y quiero un asistente para mi negocio ({label}).",
    you: "Cliente",
  },
  en: {
    sub: "Pick its colour, tell it what your business does and press Simulate.",
    color: "Colour",
    hair: "Hair",
    hairColor: "Hair colour",
    glasses: "Glasses",
    none: "None",
    business: "Your business",
    placeholder: "E.g. Hair salon in Castellón. Open 9 to 8, we do cuts, colour and highlights.",
    ideas: "Ideas",
    examples: ["Hair salon in Benicàssim", "Dental clinic", "Paella restaurant", "Pilates studio", "Estate agency", "Car workshop"],
    simulate: "Simulate",
    running: "Simulating…",
    again: "Simulate again",
    needText: "Write a line about your business to start.",
    assistant: "Your assistant",
    online: "online",
    badge: "Simulation",
    trainedOn: "Learned from your description",
    empty: "Your assistant will appear here.",
    offer: "Hi! Yes, tomorrow we have openings at {s0}, {s1} and {s2}. Which works best for you?",
    pickMsg: "{time} is perfect. I'm {name}.",
    confirm: "Done, {name}: {service} tomorrow, {date}, at {time}. I'll message you the day before as a reminder.",
    checking: "Checking your Google Calendar…",
    checked: "Google Calendar checked: 3 free slots",
    eventHead: "Appointment added to your Google Calendar",
    calendarName: "Your business calendar",
    synced: "Synced",
    reminder: "Reminder scheduled for {name}, the day before",
    owner: "You'll see it in your calendar and your dashboard",
    adviceTitle: "To make it real, connect your Google Calendar.",
    advice: [
      "One click in Settings → Integrations, and you choose which calendar it uses.",
      "The assistant only offers free slots from that calendar.",
      "Every confirmed booking lands there by itself, and the customer gets a reminder.",
    ],
    want: "I want this assistant",
    wantMsg: "Hi! I tried the simulator and I'd like an assistant for my business ({label}).",
    you: "Customer",
  },
  va: {
    sub: "Tria'n el color, conta-li a què es dedica el teu negoci i prem Simular.",
    color: "Color",
    hair: "Cabell",
    hairColor: "Color de cabell",
    glasses: "Ulleres",
    none: "Cap",
    business: "El teu negoci",
    placeholder: "Ex.: Perruqueria a Castelló. Obrim de 9 a 20 i fem talls, color i metxes.",
    ideas: "Idees",
    examples: ["Perruqueria a Benicàssim", "Clínica dental", "Restaurant d'arrossos", "Estudi de pilates", "Immobiliària", "Taller mecànic"],
    simulate: "Simular",
    running: "Simulant…",
    again: "Simular una altra vegada",
    needText: "Escriu una línia sobre el teu negoci per a començar.",
    assistant: "El teu assistent",
    online: "en línia",
    badge: "Simulació",
    trainedOn: "Après de la teua descripció",
    empty: "El teu assistent apareixerà ací.",
    offer: "Hola! Sí, demà tenim lloc a les {s0}, {s1} i {s2}. Quina et va millor?",
    pickMsg: "A les {time}, perfecte. Soc {name}.",
    confirm: "Fet, {name}: {service} demà, {date}, a les {time}. T'escriuré el dia abans per a recordar-t'ho.",
    checking: "Consultant el teu Google Calendar…",
    checked: "Google Calendar consultat: 3 forats lliures",
    eventHead: "Cita creada al teu Google Calendar",
    calendarName: "Calendari del teu negoci",
    synced: "Sincronitzat",
    reminder: "Recordatori programat per a {name}, el dia abans",
    owner: "La veuràs al teu calendari i al teu panell",
    adviceTitle: "Per a fer-ho real, connecta el teu Google Calendar.",
    advice: [
      "El connectes amb un clic des d'Ajustos → Integracions i tries quin calendari usa.",
      "L'assistent només oferix forats lliures d'eixe calendari.",
      "Cada cita confirmada s'hi apunta sola, i el client rep el seu recordatori.",
    ],
    want: "Vull este assistent",
    wantMsg: "Hola! He provat el simulador i vull un assistent per al meu negoci ({label}).",
    you: "Client",
  },
};

type Step =
  | { kind: "customer"; text: string }
  | { kind: "bot"; text: string }
  | { kind: "typing" }
  | { kind: "check"; done: boolean }
  | { kind: "event" }
  | { kind: "note"; icon: "bell" | "eye"; text: string }
  | { kind: "advice" };

type Plan = { step: Step; wait: number; replaceLast?: boolean };

function addMinutes(hhmm: string, minutes: number): string {
  const [h, m] = hhmm.split(":").map(Number);
  const total = h * 60 + m + minutes;
  return `${String(Math.floor(total / 60) % 24).padStart(2, "0")}:${String(total % 60).padStart(2, "0")}`;
}

function CalendarIcon({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round" className={className} aria-hidden="true">
      <rect x="3" y="4.5" width="18" height="16" rx="2.5" />
      <path d="M3 9.5h18M8 2.5v4M16 2.5v4" />
      <path d="M8.5 14.5l2.2 2.2 4.8-4.7" />
    </svg>
  );
}

function NoteIcon({ name, className }: { name: "bell" | "eye"; className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round" className={className} aria-hidden="true">
      {name === "bell" ? (
        <path d="M6 8a6 6 0 1 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.9 1.9 0 0 0 3.4 0" />
      ) : (
        <>
          <path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z" />
          <circle cx="12" cy="12" r="3" />
        </>
      )}
    </svg>
  );
}

export default function BotSimulator() {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const [colorId, setColorId] = useState<PetColorId>(COLORS[0].id);
  const [hairId, setHairId] = useState<PetHairId | "">("");
  const [hairColorId, setHairColorId] = useState<PetHairColorId>(PET_HAIR_COLORS[0].id);
  const [glassesId, setGlassesId] = useState<PetGlassesId | "">("");
  const [description, setDescription] = useState("");
  const [steps, setSteps] = useState<Step[]>([]);
  const [running, setRunning] = useState(false);
  const [ran, setRan] = useState<{ kind: Kind; description: string } | null>(null);
  const [hint, setHint] = useState(false);
  const timers = useRef<ReturnType<typeof setTimeout>[]>([]);
  const logRef = useRef<HTMLDivElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
  const descId = useId();
  const hintId = useId();

  const color = COLORS.find((x) => x.id === colorId) ?? COLORS[0];
  const palette = color.palette;
  const look = mascotPropsOf({
    color: colorId,
    ...(hairId ? { hair: hairId, hairColor: hairColorId } : {}),
    ...(glassesId ? { glasses: glassesId } : {}),
  });
  const tint = `color-mix(in srgb, ${palette.body} 16%, white)`;

  const scenario = ran ? SCENARIOS[ran.kind] : null;
  const time = scenario ? scenario.slots[scenario.pick] : "";

  const dateLabel = useMemo(() => {
    const d = new Date();
    d.setDate(d.getDate() + 1);
    return new Intl.DateTimeFormat(BCP47[lang], { weekday: "long", day: "numeric", month: "long" }).format(d);
  }, [lang]);

  useEffect(() => () => timers.current.forEach(clearTimeout), []);

  useEffect(() => {
    const el = logRef.current;
    if (el) el.scrollTo({ top: el.scrollHeight, behavior: "smooth" });
  }, [steps]);

  function simulate() {
    const text = description.trim();
    if (!text) {
      setHint(true);
      return;
    }
    setHint(false);
    timers.current.forEach(clearTimeout);
    timers.current = [];

    const kind = detectKind(text);
    const s = SCENARIOS[kind];
    const slot = s.slots[s.pick];
    const vars = {
      s0: s.slots[0],
      s1: s.slots[1],
      s2: s.slots[2],
      time: slot,
      name: s.customer,
      service: pick(s.service, lang),
      date: dateLabel,
    };

    const plan: Plan[] = [
      { step: { kind: "customer", text: pick(s.ask, lang) }, wait: 500 },
      { step: { kind: "check", done: false }, wait: 700 },
      { step: { kind: "check", done: true }, wait: 1100, replaceLast: true },
      { step: { kind: "typing" }, wait: 400 },
      { step: { kind: "bot", text: fill(c.offer, vars) }, wait: 1300, replaceLast: true },
      { step: { kind: "customer", text: fill(c.pickMsg, vars) }, wait: 1500 },
      { step: { kind: "typing" }, wait: 400 },
      { step: { kind: "bot", text: fill(c.confirm, vars) }, wait: 1500, replaceLast: true },
      { step: { kind: "event" }, wait: 900 },
      { step: { kind: "note", icon: "bell", text: fill(c.reminder, vars) }, wait: 800 },
      { step: { kind: "note", icon: "eye", text: c.owner }, wait: 600 },
      { step: { kind: "advice" }, wait: 900 },
    ];

    setRan({ kind, description: text });
    if (window.matchMedia("(max-width: 1023px)").matches) {
      panelRef.current?.scrollIntoView({ behavior: "smooth", block: "start" });
    }

    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      const all: Step[] = [];
      for (const p of plan) {
        if (p.replaceLast) all.pop();
        if (p.step.kind !== "typing") all.push(p.step);
      }
      setSteps(all);
      setRunning(false);
      return;
    }

    setSteps([]);
    setRunning(true);
    let at = 0;
    plan.forEach((p, i) => {
      at += p.wait;
      timers.current.push(
        setTimeout(() => {
          setSteps((prev) => (p.replaceLast ? [...prev.slice(0, -1), p.step] : [...prev, p.step]));
          if (i === plan.length - 1) setRunning(false);
        }, at),
      );
    });
  }

  const endTime = scenario ? addMinutes(time, scenario.minutes) : "";
  const eventTitle = scenario
    ? `${pick(scenario.service, lang).charAt(0).toUpperCase()}${pick(scenario.service, lang).slice(1)} · ${scenario.customer}`
    : "";

  return (
    <div className="grid gap-10 lg:grid-cols-[minmax(0,25rem)_minmax(0,1fr)] lg:gap-14">
      {/* CONFIGURATOR */}
      <form
        className="flex flex-col"
        onSubmit={(e) => {
          e.preventDefault();
          simulate();
        }}
      >
        <div className="flex items-center gap-5">
          <AssistantMascot {...look} className="h-auto w-24 shrink-0" />
          <p className="text-pretty text-[15px] leading-relaxed text-zinc-600">{c.sub}</p>
        </div>

        <fieldset className="mt-8">
          <legend className="text-sm font-semibold text-zinc-900">
            {c.color} <span className="font-normal text-zinc-500">· {pick(color.name, lang)}</span>
          </legend>
          <div className="mt-2.5 -mx-0.5 flex flex-wrap gap-1.5">
            {COLORS.map((opt) => (
              <label key={opt.id} className="swatch relative cursor-pointer p-0.5">
                <input
                  type="radio"
                  name="sim-color"
                  value={opt.id}
                  checked={opt.id === colorId}
                  onChange={() => setColorId(opt.id)}
                  className="peer sr-only"
                  aria-label={pick(opt.name, lang)}
                />
                <span
                  className="block h-10 w-10 rounded-full ring-1 ring-inset ring-black/10 transition-transform duration-150 peer-checked:scale-110 peer-checked:ring-2 peer-checked:ring-zinc-900 peer-checked:ring-offset-2 peer-focus-visible:ring-2 peer-focus-visible:ring-[#25D366] peer-focus-visible:ring-offset-2"
                  style={{ background: opt.palette.body }}
                  aria-hidden="true"
                />
              </label>
            ))}
          </div>
        </fieldset>

        <fieldset className="mt-6">
          <legend className="text-sm font-semibold text-zinc-900">{c.hair}</legend>
          <div className="mt-1.5 flex flex-wrap gap-x-2">
            {[{ id: "" as const, name: c.none }, ...PET_HAIRS.map((h) => ({ id: h.id, name: pick(h.name, lang) }))].map(
              (opt) => (
                <label key={opt.id || "none"} className="relative cursor-pointer py-1.5">
                  <input
                    type="radio"
                    name="sim-hair"
                    value={opt.id}
                    checked={opt.id === hairId}
                    onChange={() => setHairId(opt.id)}
                    className="peer sr-only"
                  />
                  <span className={SIM_PILL}>{opt.name}</span>
                </label>
              ),
            )}
          </div>
        </fieldset>

        {hairId && (
          <fieldset className="mt-6">
            <legend className="text-sm font-semibold text-zinc-900">
              {c.hairColor}{" "}
              <span className="font-normal text-zinc-500">
                · {pick((PET_HAIR_COLORS.find((x) => x.id === hairColorId) ?? PET_HAIR_COLORS[0]).name, lang)}
              </span>
            </legend>
            <div className="mt-2.5 -mx-0.5 flex flex-wrap gap-1.5">
              {PET_HAIR_COLORS.map((opt) => (
                <label key={opt.id} className="swatch relative cursor-pointer p-0.5">
                  <input
                    type="radio"
                    name="sim-hair-color"
                    value={opt.id}
                    checked={opt.id === hairColorId}
                    onChange={() => setHairColorId(opt.id)}
                    className="peer sr-only"
                    aria-label={pick(opt.name, lang)}
                  />
                  <span
                    className="block h-10 w-10 rounded-full ring-1 ring-inset ring-black/10 transition-transform duration-150 peer-checked:scale-110 peer-checked:ring-2 peer-checked:ring-zinc-900 peer-checked:ring-offset-2 peer-focus-visible:ring-2 peer-focus-visible:ring-[#25D366] peer-focus-visible:ring-offset-2"
                    style={{ background: opt.fill }}
                    aria-hidden="true"
                  />
                </label>
              ))}
            </div>
          </fieldset>
        )}

        <fieldset className="mt-6">
          <legend className="text-sm font-semibold text-zinc-900">{c.glasses}</legend>
          <div className="mt-1.5 flex flex-wrap gap-x-2">
            {[{ id: "" as const, name: c.none }, ...PET_GLASSES.map((g) => ({ id: g.id, name: pick(g.name, lang) }))].map(
              (opt) => (
                <label key={opt.id || "none"} className="relative cursor-pointer py-1.5">
                  <input
                    type="radio"
                    name="sim-glasses"
                    value={opt.id}
                    checked={opt.id === glassesId}
                    onChange={() => setGlassesId(opt.id)}
                    className="peer sr-only"
                  />
                  <span className={SIM_PILL}>{opt.name}</span>
                </label>
              ),
            )}
          </div>
        </fieldset>

        <label htmlFor={descId} className="mt-8 text-sm font-semibold text-zinc-900">
          {c.business}
        </label>
        <textarea
          id={descId}
          rows={4}
          maxLength={280}
          value={description}
          onChange={(e) => {
            setDescription(e.target.value);
            if (hint) setHint(false);
          }}
          placeholder={c.placeholder}
          aria-describedby={hint ? hintId : undefined}
          aria-invalid={hint || undefined}
          className={`mt-2 w-full resize-none rounded-xl border bg-white px-4 py-3 text-[15px] leading-relaxed text-zinc-900 placeholder:text-zinc-400 outline-none transition-colors focus:border-zinc-400 focus:ring-2 focus:ring-[#25D366] ${
            hint ? "border-red-400" : "border-zinc-200"
          }`}
        />
        {hint && (
          <p id={hintId} role="alert" className="mt-2 text-sm text-red-600">
            {c.needText}
          </p>
        )}

        <div className="mt-4">
          <p className="text-xs font-medium text-zinc-500">{c.ideas}</p>
          <div className="mt-2 flex flex-wrap gap-2">
            {c.examples.map((ex) => (
              <button
                key={ex}
                type="button"
                onClick={() => {
                  setDescription(ex);
                  setHint(false);
                }}
                className="rounded-full border border-zinc-200 px-3 py-1.5 text-[13px] font-medium text-zinc-700 hover:border-zinc-300 hover:bg-zinc-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] transition-colors"
              >
                {ex}
              </button>
            ))}
          </div>
        </div>

        <button
          type="submit"
          disabled={running}
          className="mt-8 inline-flex items-center justify-center gap-2 self-start rounded-full bg-zinc-900 px-7 py-3.5 text-base font-semibold text-white hover:bg-zinc-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 disabled:cursor-progress disabled:opacity-60 transition-colors"
        >
          <svg viewBox="0 0 24 24" fill="currentColor" className="h-4 w-4" aria-hidden="true">
            <path d="M7 4.5v15l12-7.5z" />
          </svg>
          {running ? c.running : ran ? c.again : c.simulate}
        </button>
      </form>

      {/* CHAT */}
      <div ref={panelRef} className="scroll-mt-24 flex h-[min(640px,85svh)] min-h-[520px] flex-col overflow-hidden rounded-2xl border border-zinc-200 bg-zinc-50">
        <div className="flex items-center gap-3 border-b border-zinc-200 bg-white px-4 py-3">
          <AssistantMascot {...look} className="h-auto w-10 shrink-0" />
          <div className="min-w-0 flex-1">
            <p className="truncate text-[15px] font-semibold text-zinc-900">{c.assistant}</p>
            <p className="truncate text-xs text-zinc-500">
              {scenario ? `${pick(scenario.label, lang)} · ` : ""}
              {c.online}
            </p>
          </div>
          <span className="rounded-full border border-zinc-200 px-2.5 py-1 text-[11px] font-semibold uppercase tracking-[0.06em] text-zinc-500">
            {c.badge}
          </span>
        </div>

        <div ref={logRef} role="log" aria-live="polite" className="flex-1 overflow-y-auto px-4 py-5">
          {!ran ? (
            <div className="flex h-full flex-col items-center justify-center text-center">
              <AssistantMascot {...look} className="h-auto w-28 opacity-90" />
              <p className="mt-4 text-[15px] text-zinc-500">{c.empty}</p>
            </div>
          ) : (
            <div className="flex flex-col gap-3">
              <div className="sim-in mx-auto max-w-[90%] rounded-xl border border-dashed border-zinc-300 px-3 py-2 text-center text-xs leading-relaxed text-zinc-500">
                <span className="font-semibold text-zinc-600">{c.trainedOn}:</span> “{ran.description}”
              </div>

              {steps.map((st, i) => {
                switch (st.kind) {
                  case "customer":
                    return (
                      <div key={i} className="sim-in max-w-[82%] self-start">
                        <p className="mb-1 text-[11px] font-medium text-zinc-500">
                          {scenario?.customer} · {c.you}
                        </p>
                        <p className="rounded-2xl rounded-tl-md border border-zinc-200 bg-white px-3.5 py-2.5 text-[15px] leading-snug text-zinc-900">
                          {st.text}
                        </p>
                      </div>
                    );
                  case "bot":
                    return (
                      <p
                        key={i}
                        className="sim-in max-w-[82%] self-end rounded-2xl rounded-tr-md px-3.5 py-2.5 text-[15px] leading-snug text-zinc-900"
                        style={{ background: tint }}
                      >
                        {st.text}
                      </p>
                    );
                  case "typing":
                    return (
                      <div key={i} className="flex items-center gap-1 self-end rounded-2xl rounded-tr-md px-4 py-3.5" style={{ background: tint }} aria-hidden="true">
                        <span className="typing-dot" />
                        <span className="typing-dot [animation-delay:160ms]" />
                        <span className="typing-dot [animation-delay:320ms]" />
                      </div>
                    );
                  case "check":
                    return (
                      <p
                        key={i}
                        className={`sim-in mx-auto inline-flex items-center gap-2 rounded-full px-3 py-1.5 text-xs font-medium ${
                          st.done ? "bg-white text-zinc-700 ring-1 ring-zinc-200" : "bg-white text-zinc-500 ring-1 ring-zinc-200"
                        }`}
                      >
                        {st.done ? (
                          <CalendarIcon className="h-4 w-4 text-[#008236]" />
                        ) : (
                          <span className="sim-spin h-3.5 w-3.5 rounded-full border-2 border-zinc-300 border-t-zinc-600" aria-hidden="true" />
                        )}
                        {st.done ? c.checked : c.checking}
                      </p>
                    );
                  case "event":
                    return (
                      <div key={i} className="sim-pop mt-2 w-full overflow-hidden rounded-xl border border-zinc-200 bg-white">
                        <p className="flex items-center gap-2 border-b border-zinc-100 px-4 py-2.5 text-xs font-semibold text-[#008236]">
                          <CalendarIcon className="h-4 w-4" />
                          {c.eventHead}
                        </p>
                        <div className="px-4 py-3.5">
                          <div className="min-w-0">
                            <p className="flex items-center gap-2 text-[15px] font-semibold text-zinc-900">
                              <span className="h-2.5 w-2.5 shrink-0 rounded-full" style={{ background: palette.body }} aria-hidden="true" />
                              {eventTitle}
                            </p>
                            <p className="mt-1 text-sm text-zinc-600">
                              {dateLabel.charAt(0).toUpperCase() + dateLabel.slice(1)} ·{" "}
                              <span className="tabular-nums">
                                {time}–{endTime}
                              </span>
                            </p>
                            <p className="mt-1 flex items-center gap-1.5 text-xs text-zinc-500">
                              Google Calendar · {c.calendarName}
                              <span className="inline-flex items-center gap-1 font-medium text-[#008236]">
                                <span className="h-1.5 w-1.5 rounded-full bg-[#25D366]" aria-hidden="true" />
                                {c.synced}
                              </span>
                            </p>
                          </div>
                        </div>
                      </div>
                    );
                  case "note":
                    return (
                      <p key={i} className="sim-in flex items-center gap-2 px-1 text-[13px] text-zinc-600">
                        <NoteIcon name={st.icon} className="h-4 w-4 shrink-0 text-zinc-500" />
                        {st.text}
                      </p>
                    );
                  case "advice": {
                    const wantHref = waMeHref(fill(c.wantMsg, { label: scenario ? pick(scenario.label, lang) : "" }));
                    return (
                      <div key={i} className="sim-pop mt-3 rounded-xl bg-zinc-900 px-5 py-5 text-zinc-100">
                        <p className="flex items-start gap-2.5 text-[15px] font-semibold leading-snug">
                          <CalendarIcon className="mt-0.5 h-5 w-5 shrink-0 text-[#25D366]" />
                          {c.adviceTitle}
                        </p>
                        <ul className="mt-3 space-y-2 pl-[30px] text-sm leading-relaxed text-zinc-300">
                          {c.advice.map((line) => (
                            <li key={line} className="list-disc marker:text-zinc-600">
                              {line}
                            </li>
                          ))}
                        </ul>
                        {wantHref && (
                          <a
                            href={wantHref}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="mt-5 ml-[30px] inline-flex items-center gap-2 rounded-full bg-[#25D366] px-5 py-2.5 text-sm font-semibold text-[#052e16] hover:bg-[#1ebe5d] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 focus-visible:ring-offset-zinc-900 transition-colors"
                          >
                            {c.want}
                          </a>
                        )}
                      </div>
                    );
                  }
                }
              })}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}

