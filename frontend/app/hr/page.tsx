"use client";

import Link from "next/link";
import { useState, useEffect } from "react";
import Navbar from "@/components/Navbar";
import CookieConsent from "@/components/CookieConsent";
import CurrentYear from "@/components/CurrentYear";
import { LanguageProvider, useLanguage, pick } from "@/lib/language-context";
import { OPERATOR_NAME } from "@/lib/operator-info";

// The HR landing is served by the main web deployment, but signups must land on the
// HRExpress app (its own deployment + database), not app.expressai.bot.
const HRAPP_URL =
  process.env.NEXT_PUBLIC_HRAPP_URL || "https://hrapp.expressai.bot";

const ICONS: Record<string, React.ReactNode> = {
  chat: <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" />,
  calendar: (
    <>
      <rect x="3" y="4" width="18" height="18" rx="2" />
      <path d="M16 2v4M8 2v4M3 10h18" />
    </>
  ),
  sparkles: (
    <>
      <path d="M12 3l1.8 4.8L18.6 9.6l-4.8 1.8L12 16.2l-1.8-4.8L5.4 9.6l4.8-1.8z" />
      <path d="M18 4v3M16.5 5.5h3" />
    </>
  ),
  link: (
    <>
      <path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71" />
      <path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71" />
    </>
  ),
  chart: (
    <>
      <path d="M3 3v18h18" />
      <path d="M18 17V9M13 17V5M8 17v-3" />
    </>
  ),
  users: (
    <>
      <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" />
      <circle cx="9" cy="7" r="4" />
      <path d="M23 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75" />
    </>
  ),
  search: (
    <>
      <circle cx="11" cy="11" r="7" />
      <path d="M21 21l-4.35-4.35" />
    </>
  ),
  briefcase: (
    <>
      <rect x="2" y="7" width="20" height="14" rx="2" />
      <path d="M16 21V5a2 2 0 0 0-2-2h-4a2 2 0 0 0-2 2v16" />
    </>
  ),
  clipboard: (
    <>
      <rect x="8" y="2" width="8" height="4" rx="1" />
      <path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2" />
      <path d="M9 12l2 2 4-4" />
    </>
  ),
  clock: (
    <>
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7v5l3 2" />
    </>
  ),
  doc: (
    <>
      <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
      <path d="M14 2v6h6M9 13h6M9 17h6" />
    </>
  ),
  heart: <path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.6l-1-1a5.5 5.5 0 1 0-7.8 7.8l1 1L12 21l7.8-7.6 1-1a5.5 5.5 0 0 0 0-7.8z" />,
  shield: (
    <>
      <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" />
      <path d="M9 12l2 2 4-4" />
    </>
  ),
};

function CardIcon({ name }: { name: string }) {
  return (
    <div className="w-11 h-11 rounded-xl bg-[#25D366]/10 flex items-center justify-center text-[#25D366]">
      <svg
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth={1.8}
        strokeLinecap="round"
        strokeLinejoin="round"
        className="w-[22px] h-[22px]"
      >
        {ICONS[name] ?? ICONS.chat}
      </svg>
    </div>
  );
}

const HR_MENU = [
  { label: { en: "How it works", es: "Cómo funciona" }, href: "/#how-it-works" },
  {
    label: { en: "Use cases", es: "Casos de uso" },
    href: "/#use-cases",
    items: [
      { en: "Candidate pre-screening", es: "Pre-cribado de candidatos" },
      { en: "Interview scheduling", es: "Agenda de entrevistas" },
      { en: "Application FAQs", es: "FAQs de candidatura" },
      { en: "Employee self-service", es: "Autoservicio del empleado" },
      { en: "Onboarding", es: "Onboarding" },
      { en: "Time-off & absences", es: "Ausencias y vacaciones" },
    ],
  },
  {
    label: { en: "Features", es: "Funciones" },
    href: "/#features",
    items: [
      { en: "24/7 replies", es: "Respuestas 24/7" },
      { en: "Screening & qualification", es: "Cribado y cualificación" },
      { en: "Interview scheduling", es: "Agenda de entrevistas" },
      { en: "Policy knowledge base", es: "Base de conocimiento" },
      { en: "ATS / HRIS integrations", es: "Integraciones ATS / HRIS" },
      { en: "Analytics", es: "Analíticas" },
    ],
  },
  { label: { en: "Pricing", es: "Precios" }, href: "/#pricing" },
  { label: { en: "Book a demo", es: "Solicitar demo" }, href: "/#contact" },
];

const t = {
  en: {
    heroTag: "AI Agents for HR & Recruitment",
    heroBadge: "Built on the official WhatsApp Cloud API",
    heroBadgeTechProvider: "Official Meta Tech Provider",
    heroTitle1: "AI agents that handle HR and hiring ",
    heroTitle2: "on WhatsApp",
    heroDesc:
      "Pre-screen candidates, schedule interviews, onboard new hires and answer employee questions — automatically, 24/7, on the app your people already use every day. No portals, no apps to install.",
    ctaDemo: "Book a demo",
    ctaCases: "See use cases",
    valueTag: "Recruit · Develop · Retain",
    valueTitle: "Your HR team, amplified — not replaced",
    valueDesc:
      "Give recruiters and HR their time back. The agent handles the repetitive, high-volume conversations so your people focus on judgment, culture and the human decisions that matter.",
    valueCards: [
      {
        icon: "search",
        title: "Recruit faster",
        desc: "Pre-screen every applicant instantly, qualify against your must-haves, and book interviews without inbox ping-pong.",
      },
      {
        icon: "heart",
        title: "Develop & support",
        desc: "Onboard new hires from day one and answer policy, payroll and benefits questions the moment they come up.",
      },
      {
        icon: "shield",
        title: "Retain your people",
        desc: "Fast, consistent, always-available HR support means fewer frustrations and a workforce that feels heard.",
      },
    ],
    howTitle: "How it works",
    howDesc: "Get your HR & recruitment agent live on WhatsApp in three simple steps.",
    steps: [
      {
        step: "01",
        title: "Configure your HR agent",
        desc: "Set its tone and teach it your open roles, screening criteria, company policies, benefits and HR rules.",
      },
      {
        step: "02",
        title: "Connect to WhatsApp",
        desc: "Link your business WhatsApp number. Candidates and employees start chatting instantly — no app downloads, no logins.",
      },
      {
        step: "03",
        title: "Integrate your HR tools",
        desc: "Connect your ATS, HRIS, calendars and Google Workspace so the agent acts on real data — booking, updating and notifying.",
      },
    ],
    ucTitle: "Every HR & hiring conversation, handled",
    ucDesc: "One agent for the whole employee lifecycle — from first application to daily HR support.",
    ucRecruitLabel: "Recruitment",
    ucHrLabel: "People & HR ops",
    recruitCases: [
      {
        icon: "search",
        title: "Candidate pre-screening",
        desc: "Ask qualifying questions, check availability, salary and must-haves, and rank applicants automatically.",
      },
      {
        icon: "calendar",
        title: "Interview scheduling",
        desc: "Offer real calendar slots, book, reschedule and send reminders — no back-and-forth emails.",
      },
      {
        icon: "briefcase",
        title: "Job & application FAQs",
        desc: "Answer questions about roles, requirements, process and status so no candidate goes cold.",
      },
      {
        icon: "chat",
        title: "Keep candidates warm",
        desc: "Proactive status updates and nudges keep talent engaged through every stage of the pipeline.",
      },
    ],
    hrCases: [
      {
        icon: "clipboard",
        title: "Onboarding new hires",
        desc: "Guide new starters through paperwork, first-day info, equipment and their onboarding checklist.",
      },
      {
        icon: "clock",
        title: "Time-off & absences",
        desc: "Employees check their balance and request holidays or sick leave in chat; managers get notified to approve.",
      },
      {
        icon: "doc",
        title: "Policy & payroll helpdesk",
        desc: "Instant answers on payslips, benefits, expenses and the handbook — sourced from your own documents.",
      },
      {
        icon: "users",
        title: "Employee self-service",
        desc: "Update details, request documents and get HR support 24/7 without waiting for the HR inbox.",
      },
    ],
    featTitle: "Everything HR needs, in one agent",
    featDesc: "Purpose-built for recruitment and people operations. Available 24/7.",
    features: [
      {
        icon: "chat",
        title: "Instant replies",
        desc: "Answer candidates and employees in seconds, any time of day or night.",
      },
      {
        icon: "search",
        title: "Screening & qualification",
        desc: "Automatically qualify applicants against the criteria you define and surface the best fits.",
      },
      {
        icon: "calendar",
        title: "Interview scheduling",
        desc: "Let candidates and interviewers book, reschedule and confirm through chat.",
      },
      {
        icon: "sparkles",
        title: "Your HR knowledge",
        desc: "Train the agent on your handbook, policies, benefits and open roles.",
      },
      {
        icon: "link",
        title: "ATS & HRIS integrations",
        desc: "Connect your applicant tracking, HRIS, calendars and Google Workspace.",
      },
      {
        icon: "chart",
        title: "Hiring & HR insights",
        desc: "See what candidates and employees ask most, and where your process slows down.",
      },
    ],
    forTitle: "Built for teams that hire and support people",
    forDesc: "From growing SMEs to busy recruitment desks — the agent adapts to how you work.",
    forTags: [
      "SMEs & startups",
      "Recruitment agencies",
      "Staffing & temp",
      "In-house HR teams",
      "Hospitality & retail hiring",
      "Healthcare & care homes",
      "Logistics & warehousing",
      "Call centers",
      "Franchises",
      "Professional services",
      "Manufacturing",
      "And many more…",
    ],
    pricingTag: "Pricing",
    pricingTitle: "Automate your WhatsApp, starting free",
    pricingDesc:
      "Start free and upgrade when your customers keep you busy. No setup fees, cancel anytime.",
    pricingNote: "All plans: cancel anytime · 2 months free with annual billing",
    pricingPayments: "Secure card payment, powered by Stripe. Cancel anytime.",
    plans: [
      {
        id: "free",
        name: "Free",
        price: "€0",
        priceNote: "forever",
        tagline: "Try it with real customers",
        badge: "",
        cta: "Request a demo",
        features: [
          "1 WhatsApp bot",
          "100 messages / month",
          "AI replies & FAQs",
          "Business hours",
          "Community support",
        ],
      },
      {
        id: "basic",
        name: "Basic",
        price: "€29",
        priceNote: "/month",
        tagline: "For a growing small business",
        badge: "Most popular",
        cta: "Request a demo",
        features: [
          "1 WhatsApp bot",
          "1,000 messages / month",
          "Everything in Free",
          "Appointment booking",
          "Custom knowledge & personality",
          "Email support",
        ],
      },
      {
        id: "pro",
        name: "Pro",
        price: "€79",
        priceNote: "/month",
        tagline: "For busy, high-volume teams",
        badge: "",
        cta: "Request a demo",
        features: [
          "Up to 3 WhatsApp bots",
          "5,000 messages / month",
          "Everything in Basic",
          "Orders & payments (Bizum/Stripe)",
          "Proactive reminders & surveys",
          "Priority support",
        ],
      },
      {
        id: "business",
        name: "Business",
        price: "Custom",
        priceNote: "",
        tagline: "Unlimited scale & onboarding",
        badge: "",
        cta: "Let's talk",
        features: [
          "Unlimited bots",
          "Custom message volume",
          "Dedicated onboarding",
          "Custom integrations",
          "SLA & priority support",
        ],
      },
    ],
    contactTitle: "Book a demo",
    contactDesc:
      "Tell us about your hiring and HR needs and we'll show you how a WhatsApp agent fits your team.",
    contactThanks: "Thanks! We'll be in touch soon.",
    formName: "Name",
    formNamePh: "Your name",
    formEmail: "Work email",
    formEmailPh: "you@company.com",
    formMsg: "Tell us about your HR or hiring needs",
    formMsgPh:
      "How many hires per month? What HR questions take up your team's time? How could an agent help?",
    formSending: "Sending...",
    formSend: "Request demo",
    footer: "All rights reserved.",
    createdBy: "Created by",
    privacyPolicy: "Privacy Policy",
    termsOfService: "Terms of Service",
    dataDeletion: "Data Deletion",
    mockupSlides: [
      {
        name: "Recruiting Agent",
        online: "online",
        messages: [
          { from: "them", text: "Hi, I'm interested in the warehouse role. Is it still open?", time: "10:04" },
          { from: "me", text: "Yes it is! Quick check: are you available for full-time, and do you have a forklift license?", time: "10:04" },
          { from: "them", text: "Full-time yes, and I have the license 👍", time: "10:05" },
          { from: "me", text: "Great fit! I have interview slots Thu 11:00 or Fri 15:00 — which works?", time: "10:05" },
        ],
      },
      {
        name: "HR Assistant",
        online: "online",
        messages: [
          { from: "them", text: "Hi! How many vacation days do I have left this year?", time: "09:15" },
          { from: "me", text: "You have 12 days left. Want to request some? Just tell me the dates.", time: "09:15" },
          { from: "them", text: "Yes — Aug 4 to 8, please", time: "09:16" },
          { from: "me", text: "Done! 5 days requested (Aug 4–8). Your manager has been notified for approval ✅", time: "09:16" },
        ],
      },
      {
        name: "Onboarding Agent",
        online: "online",
        messages: [
          { from: "them", text: "First day Monday — what do I need to bring?", time: "16:20" },
          { from: "me", text: "Welcome aboard! Bring your ID and bank details. Start 9:00 at reception, ask for Marta 🙌", time: "16:20" },
          { from: "them", text: "Perfect. Where do I sign the contract?", time: "16:21" },
          { from: "me", text: "I've just sent it to your email — sign digitally and you're all set for Monday.", time: "16:21" },
        ],
      },
      {
        name: "HR Helpdesk",
        online: "online",
        messages: [
          { from: "them", text: "When is payday this month and where's my payslip?", time: "12:47" },
          { from: "me", text: "Payday is the 28th. Your June payslip is in the HR portal — want the direct link?", time: "12:47" },
          { from: "them", text: "Yes please, and how do I claim expenses?", time: "12:48" },
          { from: "me", text: "Here's the link 🔗 For expenses, send the receipt here and I'll log it for approval.", time: "12:48" },
        ],
      },
    ],
  },
  es: {
    heroTag: "Agentes IA para RR. HH. y Selección",
    heroBadge: "Construido sobre la WhatsApp Cloud API oficial",
    heroBadgeTechProvider: "Proveedor Tecnológico oficial de Meta",
    heroTitle1: "Agentes IA que gestionan RR. HH. y selección ",
    heroTitle2: "en WhatsApp",
    heroDesc:
      "Preselecciona candidatos, agenda entrevistas, incorpora nuevos empleados y responde dudas del equipo — automáticamente, 24/7, en la app que tu gente ya usa cada día. Sin portales ni apps que instalar.",
    ctaDemo: "Solicitar demo",
    ctaCases: "Ver casos de uso",
    valueTag: "Recluta · Desarrolla · Retén",
    valueTitle: "Tu equipo de RR. HH., potenciado — no reemplazado",
    valueDesc:
      "Devuelve el tiempo a selección y a RR. HH. El agente gestiona las conversaciones repetitivas y de alto volumen para que tu equipo se centre en el criterio, la cultura y las decisiones humanas que importan.",
    valueCards: [
      {
        icon: "search",
        title: "Recluta más rápido",
        desc: "Preselecciona a cada candidato al instante, cualifícalo según tus requisitos y agenda entrevistas sin ida y vuelta de correos.",
      },
      {
        icon: "heart",
        title: "Desarrolla y apoya",
        desc: "Incorpora a los nuevos desde el primer día y responde dudas de políticas, nómina y beneficios en cuanto surgen.",
      },
      {
        icon: "shield",
        title: "Retén a tu gente",
        desc: "Un soporte de RR. HH. rápido, consistente y siempre disponible reduce fricciones y hace que el equipo se sienta atendido.",
      },
    ],
    howTitle: "Cómo funciona",
    howDesc: "Pon tu agente de RR. HH. y selección en WhatsApp en tres simples pasos.",
    steps: [
      {
        step: "01",
        title: "Configura tu agente de RR. HH.",
        desc: "Define su tono y enséñale tus vacantes, criterios de cribado, políticas de empresa, beneficios y reglas de RR. HH.",
      },
      {
        step: "02",
        title: "Conéctalo a WhatsApp",
        desc: "Vincula tu número de WhatsApp Business. Candidatos y empleados empiezan a escribir al instante — sin descargas ni logins.",
      },
      {
        step: "03",
        title: "Integra tus herramientas",
        desc: "Conecta tu ATS, HRIS, calendarios y Google Workspace para que el agente actúe con datos reales — agendando, actualizando y notificando.",
      },
    ],
    ucTitle: "Cada conversación de RR. HH. y selección, resuelta",
    ucDesc: "Un solo agente para todo el ciclo del empleado — de la primera candidatura al soporte diario.",
    ucRecruitLabel: "Selección",
    ucHrLabel: "Personas y RR. HH.",
    recruitCases: [
      {
        icon: "search",
        title: "Preselección de candidatos",
        desc: "Haz preguntas de cualificación, comprueba disponibilidad, salario y requisitos, y ordena a los candidatos automáticamente.",
      },
      {
        icon: "calendar",
        title: "Agenda de entrevistas",
        desc: "Ofrece huecos reales de calendario, agenda, reprograma y envía recordatorios — sin correos de ida y vuelta.",
      },
      {
        icon: "briefcase",
        title: "FAQs de vacantes y candidatura",
        desc: "Responde sobre puestos, requisitos, proceso y estado para que ningún candidato se enfríe.",
      },
      {
        icon: "chat",
        title: "Mantén el interés del talento",
        desc: "Actualizaciones de estado y recordatorios proactivos mantienen al candidato enganchado en cada fase.",
      },
    ],
    hrCases: [
      {
        icon: "clipboard",
        title: "Onboarding de nuevos empleados",
        desc: "Guía a los recién llegados por el papeleo, la info del primer día, el equipo y su checklist de incorporación.",
      },
      {
        icon: "clock",
        title: "Ausencias y vacaciones",
        desc: "El empleado consulta su saldo y solicita vacaciones o baja en el chat; el responsable recibe aviso para aprobar.",
      },
      {
        icon: "doc",
        title: "Helpdesk de políticas y nómina",
        desc: "Respuestas instantáneas sobre nóminas, beneficios, gastos y el manual — a partir de tus propios documentos.",
      },
      {
        icon: "users",
        title: "Autoservicio del empleado",
        desc: "Actualiza datos, pide documentos y obtén soporte de RR. HH. 24/7 sin esperar al buzón de personal.",
      },
    ],
    featTitle: "Todo lo que RR. HH. necesita, en un agente",
    featDesc: "Diseñado para selección y gestión de personas. Disponible 24/7.",
    features: [
      {
        icon: "chat",
        title: "Respuestas instantáneas",
        desc: "Responde a candidatos y empleados en segundos, a cualquier hora del día o la noche.",
      },
      {
        icon: "search",
        title: "Cribado y cualificación",
        desc: "Cualifica automáticamente a los candidatos según los criterios que definas y destaca a los mejores.",
      },
      {
        icon: "calendar",
        title: "Agenda de entrevistas",
        desc: "Permite a candidatos y entrevistadores agendar, reprogramar y confirmar por chat.",
      },
      {
        icon: "sparkles",
        title: "Tu conocimiento de RR. HH.",
        desc: "Entrena al agente con tu manual, políticas, beneficios y vacantes abiertas.",
      },
      {
        icon: "link",
        title: "Integraciones ATS y HRIS",
        desc: "Conecta tu seguimiento de candidatos, HRIS, calendarios y Google Workspace.",
      },
      {
        icon: "chart",
        title: "Análisis de RR. HH.",
        desc: "Descubre qué preguntan más candidatos y empleados, y dónde se atasca tu proceso.",
      },
    ],
    forTitle: "Diseñado para equipos que contratan y cuidan a las personas",
    forDesc: "Desde pymes en crecimiento hasta mesas de selección con mucho volumen — el agente se adapta a cómo trabajas.",
    forTags: [
      "Pymes y startups",
      "Agencias de selección",
      "ETTs y trabajo temporal",
      "Equipos internos de RR. HH.",
      "Hostelería y retail",
      "Sanidad y residencias",
      "Logística y almacén",
      "Call centers",
      "Franquicias",
      "Servicios profesionales",
      "Industria y fábrica",
      "Y muchos más…",
    ],
    pricingTag: "Precios",
    pricingTitle: "Automatiza tu WhatsApp, empieza gratis",
    pricingDesc:
      "Empieza gratis y mejora tu plan cuando tus clientes te tengan ocupado. Sin cuotas de alta, cancela cuando quieras.",
    pricingNote:
      "Todos los planes: cancela cuando quieras · 2 meses gratis con pago anual",
    pricingPayments: "Pago seguro con tarjeta, con tecnología de Stripe. Cancela cuando quieras.",
    plans: [
      {
        id: "free",
        name: "Gratis",
        price: "€0",
        priceNote: "para siempre",
        tagline: "Pruébalo con clientes reales",
        badge: "",
        cta: "Solicitar demo",
        features: [
          "1 bot de WhatsApp",
          "100 mensajes / mes",
          "Respuestas IA y FAQs",
          "Horario de atención",
          "Soporte de comunidad",
        ],
      },
      {
        id: "basic",
        name: "Básico",
        price: "€29",
        priceNote: "/mes",
        tagline: "Para un pequeño negocio en crecimiento",
        badge: "Más popular",
        cta: "Solicitar demo",
        features: [
          "1 bot de WhatsApp",
          "1.000 mensajes / mes",
          "Todo lo de Gratis",
          "Agenda de citas",
          "Conocimiento y personalidad a medida",
          "Soporte por email",
        ],
      },
      {
        id: "pro",
        name: "Pro",
        price: "€79",
        priceNote: "/mes",
        tagline: "Para operaciones con mucho volumen",
        badge: "",
        cta: "Solicitar demo",
        features: [
          "Hasta 3 bots de WhatsApp",
          "5.000 mensajes / mes",
          "Todo lo de Básico",
          "Pedidos y pagos (Bizum/Stripe)",
          "Recordatorios y encuestas proactivas",
          "Soporte prioritario",
        ],
      },
      {
        id: "business",
        name: "Business",
        price: "A medida",
        priceNote: "",
        tagline: "Escala ilimitada y onboarding",
        badge: "",
        cta: "Hablemos",
        features: [
          "Bots ilimitados",
          "Volumen de mensajes a medida",
          "Onboarding dedicado",
          "Integraciones a medida",
          "SLA y soporte prioritario",
        ],
      },
    ],
    contactTitle: "Solicita una demo",
    contactDesc:
      "Cuéntanos tus necesidades de selección y RR. HH. y te mostraremos cómo un agente de WhatsApp encaja en tu equipo.",
    contactThanks: "¡Gracias! Nos pondremos en contacto pronto.",
    formName: "Nombre",
    formNamePh: "Tu nombre",
    formEmail: "Email de trabajo",
    formEmailPh: "tu@empresa.com",
    formMsg: "Cuéntanos tus necesidades de RR. HH. o selección",
    formMsgPh:
      "¿Cuántas contrataciones al mes? ¿Qué dudas de RR. HH. consumen el tiempo de tu equipo? ¿Cómo podría ayudar un agente?",
    formSending: "Enviando...",
    formSend: "Solicitar demo",
    footer: "Todos los derechos reservados.",
    createdBy: "Creado por",
    privacyPolicy: "Política de Privacidad",
    termsOfService: "Términos del Servicio",
    dataDeletion: "Eliminación de Datos",
    mockupSlides: [
      {
        name: "Agente de Selección",
        online: "en línea",
        messages: [
          { from: "them", text: "Hola, me interesa el puesto de almacén. ¿Sigue abierto?", time: "10:04" },
          { from: "me", text: "¡Sí! Una comprobación rápida: ¿tienes disponibilidad a jornada completa y carné de carretillero?", time: "10:04" },
          { from: "them", text: "Jornada completa sí, y tengo el carné 👍", time: "10:05" },
          { from: "me", text: "¡Encajas muy bien! Tengo entrevista el jue 11:00 o vie 15:00 — ¿cuál te viene mejor?", time: "10:05" },
        ],
      },
      {
        name: "Asistente RR. HH.",
        online: "en línea",
        messages: [
          { from: "them", text: "¡Hola! ¿Cuántos días de vacaciones me quedan este año?", time: "09:15" },
          { from: "me", text: "Te quedan 12 días. ¿Quieres solicitar algunos? Dime las fechas.", time: "09:15" },
          { from: "them", text: "Sí — del 4 al 8 de agosto, por favor", time: "09:16" },
          { from: "me", text: "¡Listo! 5 días solicitados (4–8 ago). Tu responsable ha sido avisado para aprobar ✅", time: "09:16" },
        ],
      },
      {
        name: "Agente de Onboarding",
        online: "en línea",
        messages: [
          { from: "them", text: "Empiezo el lunes — ¿qué necesito llevar?", time: "16:20" },
          { from: "me", text: "¡Bienvenido/a! Lleva tu DNI y datos bancarios. Entras a las 9:00 en recepción, pregunta por Marta 🙌", time: "16:20" },
          { from: "them", text: "Perfecto. ¿Dónde firmo el contrato?", time: "16:21" },
          { from: "me", text: "Te lo acabo de enviar al email — fírmalo digitalmente y listo para el lunes.", time: "16:21" },
        ],
      },
      {
        name: "Helpdesk RR. HH.",
        online: "en línea",
        messages: [
          { from: "them", text: "¿Cuándo se cobra este mes y dónde está mi nómina?", time: "12:47" },
          { from: "me", text: "El cobro es el día 28. Tu nómina de junio está en el portal de RR. HH. — ¿te paso el enlace directo?", time: "12:47" },
          { from: "them", text: "Sí por favor, ¿y cómo reclamo gastos?", time: "12:48" },
          { from: "me", text: "Aquí tienes el enlace 🔗 Para gastos, envíame el recibo por aquí y lo registro para aprobación.", time: "12:48" },
        ],
      },
    ],
  },
};

function HrContent() {
  const { lang } = useLanguage();
  const [form, setForm] = useState({ name: "", email: "", message: "" });
  const [sent, setSent] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  // Theme — dark by default, with a light option persisted across visits.
  const [theme, setTheme] = useState<"light" | "dark">("dark");
  useEffect(() => {
    try {
      if (localStorage.getItem("hr-theme") === "light") setTheme("light");
    } catch {}
  }, []);
  const toggleTheme = () =>
    setTheme((prev) => {
      const next = prev === "dark" ? "light" : "dark";
      try {
        localStorage.setItem("hr-theme", next);
      } catch {}
      return next;
    });

  const s = pick(t, lang);

  const [mockupSlide, setMockupSlide] = useState(0);
  const [mockupPaused, setMockupPaused] = useState(false);
  const slideCount = s.mockupSlides.length;
  useEffect(() => {
    if (mockupPaused) return;
    const id = setInterval(
      () => setMockupSlide((i) => (i + 1) % slideCount),
      4500,
    );
    return () => clearInterval(id);
  }, [mockupPaused, slideCount]);
  const goPrev = () => {
    setMockupSlide((i) => (i - 1 + slideCount) % slideCount);
    setMockupPaused(true);
  };
  const goNext = () => {
    setMockupSlide((i) => (i + 1) % slideCount);
    setMockupPaused(true);
  };
  const goToSlide = (i: number) => {
    setMockupSlide(i);
    setMockupPaused(true);
  };
  const slide = s.mockupSlides[mockupSlide];

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setSubmitting(true);
    try {
      await fetch("/api/demo-requests", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ...form, source: "hr" }),
      });
      setSent(true);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className={`${theme === "dark" ? "dark" : ""} min-h-screen bg-white text-zinc-900 dark:bg-zinc-950 dark:text-zinc-100 font-sans`}>
      <Navbar
        menu={HR_MENU}
        ctaLabel={{ en: "Book a demo", es: "Solicitar demo" }}
        theme={theme}
        onToggleTheme={toggleTheme}
        appUrl={HRAPP_URL}
        brand="HRExpress"
      />

      {/* HERO */}
      <section className="pt-32 pb-24 px-6 bg-gradient-to-b from-[#f0fdf4] to-white dark:from-zinc-900 dark:to-zinc-950">
        <div className="max-w-7xl mx-auto grid lg:grid-cols-2 gap-14 lg:gap-10 items-center">
          <div className="text-center lg:text-left">
            <span className="inline-block text-xs font-semibold tracking-widest text-[#25D366] uppercase mb-4">
              {s.heroTag}
            </span>
            <h1 className="text-4xl md:text-5xl lg:text-6xl font-extrabold leading-[1.1] tracking-tight">
              {s.heroTitle1}
              <span className="text-[#25D366]">{s.heroTitle2}</span>
            </h1>
            <p className="mt-6 text-lg md:text-xl text-zinc-500 dark:text-zinc-400 max-w-xl mx-auto lg:mx-0 leading-relaxed">
              {s.heroDesc}
            </p>
            <div className="mt-10 flex flex-col sm:flex-row gap-4 justify-center lg:justify-start">
              <a
                href="#contact"
                className="bg-[#25D366] text-white font-semibold px-8 py-4 rounded-lg text-base hover:bg-[#1ebe5d] transition-colors shadow-md"
              >
                {s.ctaDemo}
              </a>
              <a
                href="#use-cases"
                className="border border-zinc-200 text-zinc-700 font-medium px-8 py-4 rounded-lg text-base hover:bg-zinc-50 dark:border-zinc-700 dark:text-zinc-200 dark:hover:bg-zinc-900 transition-colors"
              >
                {s.ctaCases}
              </a>
            </div>
            <div className="mt-8 flex flex-wrap justify-center lg:justify-start gap-3">
              <span className="inline-flex items-center gap-2 bg-white border border-zinc-200 text-zinc-600 text-sm font-medium px-4 py-2 rounded-full shadow-sm dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-300">
                <svg
                  viewBox="0 0 24 24"
                  className="w-4 h-4 text-[#25D366]"
                  fill="currentColor"
                  aria-hidden="true"
                >
                  <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 15l-5-5 1.41-1.41L10 14.17l7.59-7.59L19 8l-9 9z" />
                </svg>
                {s.heroBadge}
              </span>
              <span className="inline-flex items-center gap-2 bg-white border border-[#0866FF]/30 text-zinc-700 text-sm font-medium px-4 py-2 rounded-full shadow-sm dark:bg-zinc-900 dark:text-zinc-200">
                <svg
                  viewBox="0 0 24 24"
                  className="w-4 h-4 text-[#0866FF]"
                  fill="currentColor"
                  aria-hidden="true"
                >
                  <path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm-2 16l-4-4 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
                </svg>
                {s.heroBadgeTechProvider}
              </span>
            </div>
          </div>

          {/* Phone mockup — conversation carousel */}
          <div className="flex flex-col items-center">
            <div className="relative w-64">
              <button
                type="button"
                onClick={goPrev}
                aria-label="Previous slide"
                className="absolute top-1/2 -translate-y-1/2 -left-3 sm:-left-6 z-10 w-10 h-10 rounded-full bg-white border border-zinc-200 shadow-md flex items-center justify-center text-zinc-700 hover:text-[#25D366] hover:border-[#25D366]/40 transition-colors dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-200"
              >
                <svg viewBox="0 0 24 24" className="w-5 h-5" fill="none" stroke="currentColor" strokeWidth={2}>
                  <path strokeLinecap="round" strokeLinejoin="round" d="M15 19l-7-7 7-7" />
                </svg>
              </button>
              <div className="w-64 bg-zinc-900 rounded-[2.5rem] p-3 shadow-2xl">
                <div className="bg-[#ECE5DD] rounded-[2rem] overflow-hidden">
                  <div className="bg-[#075E54] text-white px-4 py-3 flex items-center gap-3">
                    <div className="w-9 h-9 rounded-full bg-[#25D366] flex items-center justify-center text-white text-sm font-bold flex-shrink-0">
                      AI
                    </div>
                    <div className="text-left">
                      <p className="text-sm font-semibold leading-none">{slide.name}</p>
                      <p className="text-xs opacity-75 mt-0.5">{slide.online}</p>
                    </div>
                  </div>
                  <div
                    key={mockupSlide}
                    className="px-3 py-4 space-y-2 min-h-[14rem] animate-[slide-fade_0.4s_ease]"
                  >
                    {slide.messages.map((m, i) => (
                      <div
                        key={i}
                        className={
                          m.from === "me"
                            ? "bg-[#DCF8C6] rounded-2xl rounded-tr-sm px-3 py-2 max-w-[80%] ml-auto shadow-sm"
                            : "bg-white rounded-2xl rounded-tl-sm px-3 py-2 max-w-[80%] shadow-sm"
                        }
                      >
                        <p className="text-xs text-zinc-700">{m.text}</p>
                        <p className="text-[10px] text-zinc-400 text-right mt-1">{m.time}</p>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
              <button
                type="button"
                onClick={goNext}
                aria-label="Next slide"
                className="absolute top-1/2 -translate-y-1/2 -right-3 sm:-right-6 z-10 w-10 h-10 rounded-full bg-white border border-zinc-200 shadow-md flex items-center justify-center text-zinc-700 hover:text-[#25D366] hover:border-[#25D366]/40 transition-colors dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-200"
              >
                <svg viewBox="0 0 24 24" className="w-5 h-5" fill="none" stroke="currentColor" strokeWidth={2}>
                  <path strokeLinecap="round" strokeLinejoin="round" d="M9 5l7 7-7 7" />
                </svg>
              </button>
            </div>

            {/* Carousel dots */}
            <div className="mt-6 flex items-center gap-2">
              {s.mockupSlides.map((_, i) => (
                <button
                  key={i}
                  type="button"
                  onClick={() => goToSlide(i)}
                  aria-label={`Slide ${i + 1}`}
                  className={`h-2.5 rounded-full transition-all ${
                    i === mockupSlide ? "w-6 bg-[#25D366]" : "w-2.5 bg-zinc-300 hover:bg-zinc-400 dark:bg-zinc-600 dark:hover:bg-zinc-500"
                  }`}
                />
              ))}
            </div>
          </div>
        </div>
      </section>

      {/* VALUE — recruit / develop / retain */}
      <section className="py-20 px-6 bg-gradient-to-br from-[#25D366]/10 via-[#0ea5e9]/5 to-[#25D366]/5 dark:via-zinc-900 dark:to-zinc-950">
        <div className="max-w-6xl mx-auto">
          <div className="text-center mb-12">
            <span className="inline-block text-xs font-semibold tracking-widest text-[#25D366] uppercase mb-4 bg-[#25D366]/10 px-4 py-1.5 rounded-full">
              {s.valueTag}
            </span>
            <h2 className="text-3xl md:text-4xl font-extrabold leading-tight tracking-tight">
              {s.valueTitle}
            </h2>
            <p className="mt-5 text-lg text-zinc-600 dark:text-zinc-300 max-w-2xl mx-auto leading-relaxed">
              {s.valueDesc}
            </p>
          </div>
          <div className="grid sm:grid-cols-3 gap-6">
            {s.valueCards.map((c) => (
              <div
                key={c.title}
                className="bg-white/80 backdrop-blur rounded-2xl p-6 border border-white/50 shadow-sm text-center dark:bg-zinc-900/60 dark:border-zinc-800"
              >
                <div className="mb-3 flex justify-center">
                  <CardIcon name={c.icon} />
                </div>
                <h3 className="font-semibold text-lg mb-1">{c.title}</h3>
                <p className="text-zinc-500 dark:text-zinc-400 text-sm">{c.desc}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* HOW IT WORKS */}
      <section id="how-it-works" className="py-24 px-6 bg-white dark:bg-zinc-950">
        <div className="max-w-6xl mx-auto">
          <h2 className="text-3xl md:text-4xl font-bold text-center mb-4">{s.howTitle}</h2>
          <p className="text-center text-zinc-500 dark:text-zinc-400 mb-16 max-w-lg mx-auto">{s.howDesc}</p>
          <div className="grid md:grid-cols-3 gap-10">
            {s.steps.map(({ step, title, desc }) => (
              <div key={step} className="flex flex-col gap-4">
                <span className="text-4xl font-black text-[#25D366] opacity-30">{step}</span>
                <h3 className="text-xl font-semibold">{title}</h3>
                <p className="text-zinc-500 dark:text-zinc-400 leading-relaxed">{desc}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* USE CASES */}
      <section id="use-cases" className="py-24 px-6 bg-[#f0fdf4] dark:bg-zinc-950">
        <div className="max-w-6xl mx-auto">
          <h2 className="text-3xl md:text-4xl font-bold text-center mb-4">{s.ucTitle}</h2>
          <p className="text-center text-zinc-500 dark:text-zinc-400 mb-14 max-w-xl mx-auto">{s.ucDesc}</p>

          <div className="space-y-10">
            <div>
              <div className="flex items-center gap-3 mb-6">
                <span className="text-xs font-semibold tracking-widest text-[#25D366] uppercase">
                  {s.ucRecruitLabel}
                </span>
                <span className="h-px flex-1 bg-zinc-200 dark:bg-zinc-700" />
              </div>
              <div className="grid sm:grid-cols-2 lg:grid-cols-4 gap-6">
                {s.recruitCases.map(({ icon, title, desc }) => (
                  <div key={title} className="bg-white dark:bg-zinc-900 rounded-2xl p-6 shadow-sm border border-zinc-100 dark:border-zinc-800">
                    <CardIcon name={icon} />
                    <h3 className="mt-4 font-semibold text-lg">{title}</h3>
                    <p className="mt-2 text-zinc-500 dark:text-zinc-400 text-sm leading-relaxed">{desc}</p>
                  </div>
                ))}
              </div>
            </div>

            <div>
              <div className="flex items-center gap-3 mb-6">
                <span className="text-xs font-semibold tracking-widest text-[#25D366] uppercase">
                  {s.ucHrLabel}
                </span>
                <span className="h-px flex-1 bg-zinc-200 dark:bg-zinc-700" />
              </div>
              <div className="grid sm:grid-cols-2 lg:grid-cols-4 gap-6">
                {s.hrCases.map(({ icon, title, desc }) => (
                  <div key={title} className="bg-white dark:bg-zinc-900 rounded-2xl p-6 shadow-sm border border-zinc-100 dark:border-zinc-800">
                    <CardIcon name={icon} />
                    <h3 className="mt-4 font-semibold text-lg">{title}</h3>
                    <p className="mt-2 text-zinc-500 dark:text-zinc-400 text-sm leading-relaxed">{desc}</p>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* FEATURES */}
      <section id="features" className="py-24 px-6 bg-white dark:bg-zinc-950">
        <div className="max-w-6xl mx-auto">
          <h2 className="text-3xl md:text-4xl font-bold text-center mb-4">{s.featTitle}</h2>
          <p className="text-center text-zinc-500 dark:text-zinc-400 mb-16 max-w-lg mx-auto">{s.featDesc}</p>
          <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-6">
            {s.features.map(({ icon, title, desc }) => (
              <div key={title} className="bg-zinc-50 dark:bg-zinc-900 rounded-2xl p-6 border border-zinc-100 dark:border-zinc-800">
                <CardIcon name={icon} />
                <h3 className="mt-4 font-semibold text-lg">{title}</h3>
                <p className="mt-2 text-zinc-500 dark:text-zinc-400 text-sm leading-relaxed">{desc}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* PRICING */}
      <section
        id="pricing"
        className="py-24 px-6 bg-gradient-to-b from-white to-[#f0fdf4] dark:from-zinc-950 dark:to-zinc-900"
      >
        <div className="max-w-6xl mx-auto">
          <div className="text-center">
            <span className="inline-block text-xs font-semibold tracking-widest text-[#25D366] uppercase mb-4">
              {s.pricingTag}
            </span>
          </div>
          <h2 className="text-3xl md:text-4xl font-bold text-center mb-4">
            {s.pricingTitle}
          </h2>
          <p className="text-center text-zinc-500 dark:text-zinc-400 mb-3 max-w-xl mx-auto">
            {s.pricingDesc}
          </p>
          <p className="text-center text-zinc-400 text-sm mb-14">
            {s.pricingNote}
          </p>
          <div className="grid md:grid-cols-2 lg:grid-cols-4 gap-6 items-stretch">
            {s.plans.map((plan) => {
              const highlighted = plan.id === "basic";
              // Dashboard access is invite-only: every plan funnels into the
              // demo-request form instead of open signup.
              const href = "#contact";
              return (
                <div
                  key={plan.id}
                  className={`relative flex flex-col rounded-2xl p-6 bg-white dark:bg-zinc-900 border ${
                    highlighted
                      ? "border-[#25D366] shadow-xl ring-2 ring-[#25D366]/30 lg:scale-105"
                      : "border-zinc-100 dark:border-zinc-800 shadow-sm"
                  }`}
                >
                  {plan.badge && (
                    <span className="absolute -top-3 left-1/2 -translate-x-1/2 bg-[#25D366] text-white text-xs font-semibold px-3 py-1 rounded-full whitespace-nowrap shadow">
                      {plan.badge}
                    </span>
                  )}
                  <h3 className="font-bold text-xl">{plan.name}</h3>
                  <p className="text-zinc-500 dark:text-zinc-400 text-sm mt-1 min-h-10">
                    {plan.tagline}
                  </p>
                  <div className="mt-4 flex items-baseline gap-1">
                    <span className="text-4xl font-extrabold">{plan.price}</span>
                    {plan.priceNote && (
                      <span className="text-zinc-400 text-sm">
                        {plan.priceNote}
                      </span>
                    )}
                  </div>
                  <ul className="mt-6 space-y-3 flex-1">
                    {plan.features.map((f) => (
                      <li
                        key={f}
                        className="flex items-start gap-2 text-sm text-zinc-600 dark:text-zinc-300"
                      >
                        <svg
                          viewBox="0 0 24 24"
                          className="w-4 h-4 text-[#25D366] flex-shrink-0 mt-0.5"
                          fill="currentColor"
                          aria-hidden="true"
                        >
                          <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 15l-5-5 1.41-1.41L10 14.17l7.59-7.59L19 8l-9 9z" />
                        </svg>
                        {f}
                      </li>
                    ))}
                  </ul>
                  <a
                    href={href}
                    className={`mt-8 text-center font-semibold px-6 py-3 rounded-lg transition-colors ${
                      highlighted
                        ? "bg-[#25D366] text-white hover:bg-[#1ebe5d] shadow-md"
                        : "border border-zinc-200 text-zinc-700 hover:bg-zinc-50 dark:border-zinc-700 dark:text-zinc-200 dark:hover:bg-zinc-900"
                    }`}
                  >
                    {plan.cta}
                  </a>
                </div>
              );
            })}
          </div>
          <p className="text-center text-zinc-400 text-sm mt-10">
            {s.pricingPayments}
          </p>
        </div>
      </section>

      {/* WHO IT'S FOR */}
      <section className="py-24 px-6 bg-[#f0fdf4] dark:bg-zinc-950">
        <div className="max-w-6xl mx-auto text-center">
          <h2 className="text-3xl md:text-4xl font-bold mb-4">{s.forTitle}</h2>
          <p className="text-zinc-500 dark:text-zinc-400 mb-12 max-w-lg mx-auto">{s.forDesc}</p>
          <div className="flex flex-wrap justify-center gap-3">
            {s.forTags.map((tag) => (
              <span
                key={tag}
                className="bg-white text-zinc-700 px-4 py-2 rounded-full text-sm font-medium border border-zinc-100 shadow-sm dark:bg-zinc-900 dark:text-zinc-200 dark:border-zinc-800"
              >
                {tag}
              </span>
            ))}
          </div>
        </div>
      </section>

      {/* CONTACT / DEMO */}
      <section id="contact" className="py-24 px-6 bg-white dark:bg-zinc-950">
        <div className="max-w-xl mx-auto">
          <h2 className="text-3xl md:text-4xl font-bold text-center mb-3">{s.contactTitle}</h2>
          <p className="text-center text-zinc-500 dark:text-zinc-400 mb-10">{s.contactDesc}</p>
          {sent ? (
            <div className="text-center py-12">
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={1.8}
                strokeLinecap="round"
                strokeLinejoin="round"
                className="w-14 h-14 mx-auto text-[#25D366]"
              >
                <path d="M22 11.08V12a10 10 0 1 1-5.93-9.14" />
                <path d="M22 4L12 14.01l-3-3" />
              </svg>
              <p className="mt-4 text-lg font-semibold text-zinc-800 dark:text-zinc-100">{s.contactThanks}</p>
            </div>
          ) : (
            <form
              onSubmit={handleSubmit}
              className="bg-white dark:bg-zinc-900 rounded-2xl shadow-sm border border-zinc-100 dark:border-zinc-800 p-8 space-y-5"
            >
              <div>
                <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{s.formName}</label>
                <input
                  type="text"
                  required
                  value={form.name}
                  onChange={(e) => setForm({ ...form, name: e.target.value })}
                  className="w-full border border-zinc-200 dark:border-zinc-700 dark:bg-zinc-800 dark:text-zinc-100 dark:placeholder-zinc-500 rounded-xl px-4 py-3 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition"
                  placeholder={s.formNamePh}
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{s.formEmail}</label>
                <input
                  type="email"
                  required
                  value={form.email}
                  onChange={(e) => setForm({ ...form, email: e.target.value })}
                  className="w-full border border-zinc-200 dark:border-zinc-700 dark:bg-zinc-800 dark:text-zinc-100 dark:placeholder-zinc-500 rounded-xl px-4 py-3 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition"
                  placeholder={s.formEmailPh}
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{s.formMsg}</label>
                <textarea
                  rows={4}
                  value={form.message}
                  onChange={(e) => setForm({ ...form, message: e.target.value })}
                  className="w-full border border-zinc-200 dark:border-zinc-700 dark:bg-zinc-800 dark:text-zinc-100 dark:placeholder-zinc-500 rounded-xl px-4 py-3 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition resize-none"
                  placeholder={s.formMsgPh}
                />
              </div>
              <button
                type="submit"
                disabled={submitting}
                className="w-full bg-[#25D366] text-white font-semibold py-3 rounded-xl hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
              >
                {submitting ? s.formSending : s.formSend}
              </button>
            </form>
          )}
        </div>
      </section>

      {/* FOOTER */}
      <footer className="py-8 px-6 border-t border-zinc-100 dark:border-zinc-800 text-center text-sm text-zinc-400">
        <p>
          &copy; <CurrentYear /> ExpressAi — {s.footer}
        </p>
        <p className="mt-2 flex items-center justify-center gap-4">
          <Link href="/privacy-policy" className="hover:text-zinc-700 dark:hover:text-zinc-200 underline underline-offset-2">
            {s.privacyPolicy}
          </Link>
          <Link href="/terms-of-service" className="hover:text-zinc-700 dark:hover:text-zinc-200 underline underline-offset-2">
            {s.termsOfService}
          </Link>
          <Link href="/data-deletion" className="hover:text-zinc-700 dark:hover:text-zinc-200 underline underline-offset-2">
            {s.dataDeletion}
          </Link>
        </p>
        {OPERATOR_NAME && (
          <p className="mt-4 text-xs text-zinc-400">
            {s.createdBy} <span className="font-medium text-zinc-500 dark:text-zinc-400">{OPERATOR_NAME}</span>
          </p>
        )}
      </footer>

      <CookieConsent />

      <style>{`
        @keyframes slide-fade {
          from { opacity: 0; transform: translateY(6px); }
          to { opacity: 1; transform: translateY(0); }
        }
      `}</style>
    </div>
  );
}

export default function HrHome() {
  return (
    <LanguageProvider supported={["en", "es"]}>
      <HrContent />
    </LanguageProvider>
  );
}
