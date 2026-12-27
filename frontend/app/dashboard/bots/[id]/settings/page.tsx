"use client";

import { useEffect, useState, useCallback, useMemo, use, useRef } from "react";
import { useRouter } from "next/navigation";
import { useLanguage, pick, type Lang } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { IS_HR } from "@/lib/flavor";
import ScheduledAnnouncementsPanel from "./ScheduledAnnouncementsPanel";
import IntegrationsApiPanel from "./IntegrationsApiPanel";
import AdminAccessCard from "../AdminAccessCard";
import AssistantNotes from "../AssistantNotes";
import InstructionVersions from "../InstructionVersions";
import ContactsCard from "../ContactsCard";
import VoiceCallsPanel from "./VoiceCallsPanel";
import CatalogAssetCard from "./CatalogAssetCard";
import AvatarField from "@/components/AvatarField";
import { googleReturnNotice, useGoogleConnect, useGoogleReturnFlag } from "../useGoogleConnect";
import { useInstanceFeatures } from "@/lib/instance-features";

interface Integration {
  type: string;
  enabled: boolean;
  // SMTP-only: whether the paired IMAP leg (inbox reading) is configured and verified.
  imapEnabled?: boolean;
  // GOOGLE_CALENDAR-only: the calendar the bot reads and writes; null = the account's primary.
  calendarId?: string | null;
  calendarName?: string | null;
}

// One writable calendar of the connected Google account (GET .../google-calendar/calendars).
interface CalendarOption {
  id: string;
  name: string;
  primary: boolean;
}

interface BotAssetDocument {
  id: string;
  botId: string;
  type: "DOCUMENT";
  name: string;
  document: {
    storageKey: string;
    publicUrl: string;
    contentType: string;
    sizeBytes: number;
    originalFilename: string;
    hasExtractedText: boolean;
  };
  createdAt: string;
  updatedAt: string;
}

interface StripeConnectStatus {
  connected: boolean;
  stripeAccountId: string | null;
  livemode: boolean;
  connectedAt: string | null;
  deauthorizedAt: string | null;
}

const DOCUMENT_MIME_TYPES = [
  "application/pdf",
  "text/plain",
  "text/markdown",
  "text/csv",
  "text/x-markdown",
];

const DOCUMENT_MAX_BYTES = 10 * 1024 * 1024;

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

/** IANA zones offered in Settings → General. A bot saved with any other valid id (API,
 *  migration backfill) keeps it and is shown as-is. */
const TIMEZONE_OPTIONS = [
  "Europe/Madrid",
  "Atlantic/Canary",
  "Europe/Lisbon",
  "Europe/London",
  "Europe/Paris",
  "Europe/Berlin",
  "Europe/Rome",
  "America/Sao_Paulo",
  "America/Argentina/Buenos_Aires",
  "America/Mexico_City",
  "America/Bogota",
  "America/Lima",
  "America/Santiago",
  "America/New_York",
  "America/Chicago",
  "America/Los_Angeles",
  "UTC",
];

// Shared input styling — copied verbatim from the timezone <select> so every field in the
// Business profile group matches the rest of the General tab.
const inputCls = "w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors bg-white dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500";

// Fields that only make sense together: a change to one sends the whole group.
const FIELD_GROUPS = [
  ["avatarUrl", "avatarMascot", "avatarHair", "avatarHairColor", "avatarGlasses"],
  ["brandBackground", "brandText", "brandAccent"],
];

/** The fields the owner has not touched since the page loaded them. The assistant (with approval) or
 *  another tab can change them meanwhile, so saving must never send their old value back. */
function untouchedFields<T extends object>(form: T, loaded: T | null): Partial<Record<keyof T, undefined>> {
  if (!loaded) return {};
  const same = (key: string) => JSON.stringify(form[key as keyof T]) === JSON.stringify(loaded[key as keyof T]);
  const keys = Object.keys(form).filter((key) => (FIELD_GROUPS.find((group) => group.includes(key)) ?? [key]).every(same));
  return Object.fromEntries(keys.map((key) => [key, undefined])) as Partial<Record<keyof T, undefined>>;
}

interface Bot {
  whatsappNumber?: string | null;
  id: string;
  name: string;
  personality: string;
  avatarUrl: string | null;
  replyMode: "ALL" | "SELF_ONLY" | "WHITELIST";
  whitelistNumbers: string[];
  dailyMessageLimit: number | null;
  language: string;
  timezone?: string | null;
  notificationEmail: string | null;
  emailAllowlist: string[];
  dailyReminderEnabled?: boolean;
  dailyReminderTimezone?: string | null;
  dailyReminderInstruction?: string | null;
  orderCutoffEnabled?: boolean;
  orderCutoffHour?: number | null;
  orderCutoffMinute?: number | null;
  orderCutoffTimezone?: string | null;
  batchPreorderEnabled?: boolean;
  batchMinRations?: number | null;
  operatingHoursEnabled?: boolean;
  operatingHoursTimezone?: string | null;
  operatingHours?: { day: string; open: string; close: string }[];
  referralCampaign?: {
    enabled: boolean;
    refereeDiscountPercent: number;
    referrerRewardPercent: number;
    referrerRewardCapPerMonth: number;
    maxNewReferralsPerDay: number;
    referrerRewardTemplate?: string | null;
    reminderMilestoneEnabled: boolean;
    reminderMilestoneSize: number;
    milestoneRewardLabel?: string | null;
    milestoneRequiredPhonePrefix?: string | null;
    milestoneRewardTemplate?: string | null;
  } | null;
  capabilities?: string[];
  category?: string;
  status?: string;
  coexistence?: boolean;
  whatsappBusinessAccountId?: string | null;
  businessWebsite?: string | null;
  businessDescription?: string | null;
  businessStreet?: string | null;
  businessCity?: string | null;
  businessPostalCode?: string | null;
  businessPhone?: string | null;
  businessInstagram?: string | null;
  businessMapsUrl?: string | null;
  websiteKnowledgeStatus?: "PENDING" | "READY" | "FAILED" | null;
  websiteKnowledge?: string | null;
  websiteFetchedAt?: string | null;
  websiteFetchError?: string | null;
  instagramUsername?: string | null;
  integrations: Integration[];
}

// One editable field of an automation's generic config form (its configSchema).
type AutomationConfigField = {
  key: string;
  label: string;
  type: "BOOLEAN" | "INTEGER" | "STRING" | "TIMEZONE" | "TEMPLATE" | "DATE";
  required: boolean;
  min: number | null;
  max: number | null;
  help: string | null;
};

// One entry in a bot's automations catalog (GET /api/bots/{id}/automations).
type AutomationCatalogItem = {
  key: string;
  displayName: string;
  description: string;
  category: string;
  trigger: string;
  availability: string;
  requiredCapability: string | null;
  enabled: boolean;
  // True when the bot does not hold the required capability and this automation is only in the
  // catalog because it advertises itself. The card becomes a teaser: look and ask, never switch on.
  locked?: boolean;
  configSchema: AutomationConfigField[];
  config: Record<string, unknown>;
  channels?: string[];
};

// A rendered example for automations whose output is visual. Lives in the frontend because it is a
// marketing asset, not part of the automation's contract — and it is a committed static file, so
// showing it costs no Chromium and no render.
const AUTOMATION_SAMPLE_IMAGE: Record<string, string> = {
  "instagram-lab": "/ig/lab-sample.jpg",
};

// Channel badges on catalog cards: which messaging channels the automation operates on.
// Pill for a locked (advertised, not provisioned) automation — deliberately not the on/off pill,
// because "off" would imply the owner could turn it on.
const LOCKED_PILL_CLASS =
  "text-xs px-2 py-0.5 rounded-full bg-zinc-100 dark:bg-zinc-800 text-zinc-500 dark:text-zinc-400";


// WCAG relative-luminance contrast between two #rrggbb colours; used to warn (never block) when
// an owner picks brand text/background below AA. Their brand is their call — the warning names it.
function contrastRatioHex(a: string, b: string): number {
  const lum = (hex: string) => {
    const [r, g, bl] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255)
      .map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
    return 0.2126 * r + 0.7152 * g + 0.0722 * bl;
  };
  const la = lum(a);
  const lb = lum(b);
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

// Shared on/off status pill. Green wash when active; quiet zinc when not.
function statusPillClass(on: boolean) {
  if (on) {
    return "text-xs px-2 py-0.5 rounded-full bg-green-100 dark:bg-green-900/40 text-green-700 dark:text-green-300";
  }
  return "text-xs px-2 py-0.5 rounded-full bg-zinc-100 dark:bg-zinc-800 text-zinc-500 dark:text-zinc-400";
}

function ChannelBadges({ channels }: { channels?: string[] }) {
  const list = channels && channels.length > 0 ? channels : ["WHATSAPP"];
  return (
    <span className="inline-flex items-center gap-1">
      {list.includes("WHATSAPP") && (
        <span
          className="text-xs font-bold uppercase tracking-wide text-green-700 dark:text-[#25D366] bg-[#25D366]/10 dark:bg-[#25D366]/15 px-1.5 py-0.5 rounded-full"
          title="Works on WhatsApp"
        >
          WhatsApp
        </span>
      )}
      {list.includes("INSTAGRAM") && (
        <span
          className="text-xs font-bold uppercase tracking-wide text-fuchsia-700 dark:text-fuchsia-300 bg-fuchsia-100 dark:bg-fuchsia-900/30 px-1.5 py-0.5 rounded-full"
          title="Works on Instagram"
        >
          Instagram
        </span>
      )}
    </span>
  );
}

// Display order + labels for automation categories in the catalog.
// Shared styling for the Integrations list — each provider is its own separated card row,
// with a soft green tint when connected so the list is scannable at a glance.
const integrationRowClass = (connected: boolean) =>
  `flex items-center justify-between gap-3 rounded-xl border px-4 py-3 transition-colors ${
    connected
      ? "border-green-200 bg-green-50/60 dark:border-green-900/40 dark:bg-green-900/10"
      : "border-zinc-200/80 bg-zinc-50 hover:border-zinc-300 dark:border-zinc-800 dark:bg-zinc-800/40 dark:hover:border-zinc-700"
  }`;
// Quick-fill presets for the Email account card: host/port/security for both the SMTP (send)
// and IMAP (read) legs. Credentials are never touched by a preset.
const SMTP_PRESETS: Record<
  "gmail" | "outlook" | "ionos" | "ovh",
  { label: string; host: string; port: string; security: string; imapHost: string; imapPort: string; imapSecurity: string }
> = {
  gmail: { label: "Gmail", host: "smtp.gmail.com", port: "587", security: "STARTTLS", imapHost: "imap.gmail.com", imapPort: "993", imapSecurity: "SSL" },
  outlook: { label: "Outlook", host: "smtp.office365.com", port: "587", security: "STARTTLS", imapHost: "outlook.office365.com", imapPort: "993", imapSecurity: "SSL" },
  ionos: { label: "IONOS", host: "smtp.ionos.es", port: "587", security: "STARTTLS", imapHost: "imap.ionos.es", imapPort: "993", imapSecurity: "SSL" },
  ovh: { label: "OVH", host: "ssl0.ovh.net", port: "465", security: "SSL", imapHost: "ssl0.ovh.net", imapPort: "993", imapSecurity: "SSL" },
};

const integrationIconClass =
  "flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-zinc-200/80 bg-white text-zinc-400 dark:border-zinc-700 dark:bg-zinc-900 dark:text-zinc-500";

// Stroke icons matching the sidebar/detail icon family — no emoji in product chrome.
const INTEGRATION_ICONS: Record<string, React.ReactNode> = {
  GOOGLE_CALENDAR: (
    <>
      <rect x="3" y="4" width="18" height="18" rx="2" />
      <path d="M16 2v4M8 2v4M3 10h18" />
    </>
  ),
  GMAIL: (
    <>
      <rect x="2" y="4" width="20" height="16" rx="2" />
      <path d="m22 7-10 6L2 7" />
    </>
  ),
  SMTP: (
    <>
      <path d="M22 2 11 13" />
      <path d="M22 2 15 22l-4-9-9-4z" />
    </>
  ),
  STRIPE: (
    <>
      <rect x="2" y="5" width="20" height="14" rx="2" />
      <path d="M2 10h20" />
    </>
  ),
};

function IntegrationIcon({ type }: { type: string }) {
  return (
    <span className={integrationIconClass}>
      <svg
        className="h-[18px] w-[18px]"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth={2}
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        {INTEGRATION_ICONS[type]}
      </svg>
    </span>
  );
}
const integrationPillClass = (connected: boolean) =>
  `inline-block mt-1 rounded-full px-2 py-0.5 text-xs font-medium ${
    connected
      ? "bg-green-100 text-green-700 dark:bg-green-900/40 dark:text-green-300"
      : "bg-zinc-100 text-zinc-500 dark:bg-zinc-800 dark:text-zinc-400"
  }`;

const AUTOMATION_CATEGORY_ORDER = [
  "ENGAGEMENT",
  "MARKETING",
  "OPERATIONS",
  "PAYMENTS",
  "CRM",
  "SURVEYS",
];
const AUTOMATION_CATEGORY_LABELS: Record<string, { en: string; es: string; va: string }> = {
  ENGAGEMENT: { en: "Engagement", es: "Interacción", va: "Interacció" },
  MARKETING: { en: "Marketing", es: "Marketing", va: "Màrqueting" },
  OPERATIONS: { en: "Operations", es: "Operaciones", va: "Operacions" },
  PAYMENTS: { en: "Payments", es: "Pagos", va: "Pagaments" },
  CRM: { en: "CRM", es: "CRM", va: "CRM" },
  SURVEYS: { en: "Surveys", es: "Encuestas", va: "Enquestes" },
};

// Spanish and Valencian overrides for automation catalog cards. The backend serves
// displayName/description in English only, so these localize the copy per key; anything missing
// falls back to the backend value (see automationDisplayName/automationDescription). Keep keys in
// sync with AutomationKeys.
const AUTOMATION_I18N: Record<
  string,
  Partial<Record<Lang, { displayName: string; description: string }>>
> = {
  "daily-reminder": {
    es: {
      displayName: "Recordatorios",
      description:
        "Envía mensajes proactivos a los suscriptores según un horario: mensajes diarios" +
        " recurrentes a la hora que elige cada cliente, además de recordatorios puntuales que" +
        " piden en el chat.",
    },
    va: {
      displayName: "Recordatoris",
      description:
        "Envia missatges proactius als clients apuntats segons un horari: missatges diaris" +
        " recurrents a l'hora que tria cada client, a més de recordatoris puntuals que demanen" +
        " en el xat.",
    },
  },
  "operating-hours": {
    es: {
      displayName: "Horario de atención",
      description:
        "Aplica un horario semanal de apertura y cierre y responde en consecuencia fuera del" +
        " horario.",
    },
    va: {
      displayName: "Horari d'atenció",
      description:
        "Aplica un horari setmanal d'obertura i tancament i respon en conseqüència fora de" +
        " l'horari.",
    },
  },
  "referral-campaign": {
    es: {
      displayName: "Campaña de referidos",
      description:
        "Recompensa a los clientes por recomendar a sus amigos, con descuentos y premios por" +
        " objetivos.",
    },
    va: {
      displayName: "Campanya de referits",
      description:
        "Premia els clients per recomanar els seus amics i amigues, amb descomptes i premis per" +
        " fites.",
    },
  },
  "order-cutoff": {
    es: {
      displayName: "Cierre de pedidos del mismo día",
      description:
        "Deja de aceptar pedidos para el mismo día después de una hora configurada y los pasa" +
        " al día siguiente.",
    },
    va: {
      displayName: "Tancament de comandes del mateix dia",
      description:
        "Deixa d'acceptar comandes per al mateix dia després d'una hora configurada i les passa" +
        " al dia següent.",
    },
  },
  "batch-preorder": {
    es: {
      displayName: "Pedido por lotes",
      description:
        "Abre la cocina para un día de entrega cuando se han reservado suficientes raciones.",
    },
    va: {
      displayName: "Precomanda en lot",
      description:
        "Obri la cuina per a un dia d'entrega quan s'han reservat prou racions.",
    },
  },
  survey: {
    es: {
      displayName: "Encuesta a clientes",
      description:
        "Envía un formulario de WhatsApp en el chat cuando el cliente escribe el comando; las" +
        " respuestas se registran en la conversación y se envían por correo a la dirección de" +
        " notificaciones.",
    },
    va: {
      displayName: "Enquesta a clients",
      description:
        "Envia un formulari de WhatsApp en el xat quan el client escriu l'orde d'activació; les" +
        " respostes es registren en la conversa i s'envien per correu a l'adreça de" +
        " notificacions.",
    },
  },
  "scheduled-announcements": {
    es: {
      displayName: "Anuncios programados",
      description:
        "Envía una plantilla aprobada a los contactos elegidos automáticamente los días de la" +
        " semana y la hora que elijas; los contactos que se han dado de baja siempre se omiten y" +
        " cada envío genera un informe de entrega.",
    },
    va: {
      displayName: "Anuncis programats",
      description:
        "Envia una plantilla aprovada als contactes que tries automàticament els dies de la" +
        " setmana i a l'hora que marques; els contactes donats de baixa s'ometen sempre i cada" +
        " enviament genera un informe d'entrega.",
    },
  },
  "instagram-channel": {
    es: {
      displayName: "Respuestas automáticas en DM de Instagram",
      description:
        "Conecta el bot a una cuenta profesional de Instagram para que responda los mensajes" +
        " directos de Instagram con la misma personalidad y conocimiento que en WhatsApp. Solo" +
        " responde a mensajes iniciados por el cliente, según la política de Instagram.",
    },
    va: {
      displayName: "Respostes automàtiques als DM d'Instagram",
      description:
        "Connecta el bot a un compte professional d'Instagram perquè responga els missatges" +
        " directes d'Instagram amb la mateixa personalitat i coneixement que en WhatsApp. Només" +
        " respon a missatges iniciats pel client, segons la política d'Instagram.",
    },
  },
  "appointment-reminders": {
    es: {
      displayName: "Recordatorios de citas",
      description:
        "Guarda las citas y reservas que tus clientes hacen en el chat (una entrega, una visita," +
        " una reserva) y les envía automáticamente un recordatorio antes de la cita, 24 horas" +
        " antes por defecto. Conecta Google Calendar para ver también cada reserva en tu propio" +
        " calendario.",
    },
    va: {
      displayName: "Recordatoris de cites",
      description:
        "Guarda les cites i reserves que els teus clients fan en el xat (una entrega, una visita," +
        " una reserva) i els envia automàticament un recordatori abans de la cita, 24 hores" +
        " abans per defecte. Connecta Google Calendar per a veure també cada reserva en el teu" +
        " propi calendari.",
    },
  },
  "vacation-mode": {
    es: {
      displayName: "Modo vacaciones",
      description:
        "Pausa las entregas y los pagos durante un rango de fechas; el bot lo explica y se ofrece" +
        " a escribir al cliente a la vuelta.",
    },
    va: {
      displayName: "Mode vacances",
      description:
        "Pausa les entregues i els pagaments durant un rang de dates; el bot ho explica i s'oferix" +
        " a escriure al client a la tornada.",
    },
  },
  "owner-activity-alerts": {
    en: {
      displayName: "Customer activity alerts",
      description:
        "Tells you on WhatsApp when customers write to the bot, who they are, and when one" +
        " needs a person. Needs WhatsApp admin access linked.",
    },
    es: {
      displayName: "Alertas de actividad de clientes",
      description:
        "Te avisa por WhatsApp cuando los clientes escriben al bot, quiénes son y cuándo uno" +
        " necesita a una persona. Requiere el acceso de administración por WhatsApp vinculado.",
    },
    va: {
      displayName: "Alertes d'activitat de clients",
      description:
        "T'avisa per WhatsApp quan els clients escriuen al bot, qui són i quan un necessita una" +
        " persona. Requereix l'accés d'administració per WhatsApp vinculat.",
    },
  },
  "parking-zone-check": {
    es: {
      displayName: "Comprobación de zona de aparcamiento",
      description:
        "Cuando un cliente comparte su ubicación, el bot indica si está en una calle de" +
        " aparcamiento regulado (zona azul), con la tarifa, el tiempo máximo de estacionamiento" +
        " y si la regulación está activa en ese momento.",
    },
    va: {
      displayName: "Comprovació de zona d'aparcament",
      description:
        "Quan un client compartix la seua ubicació, el bot indica si està en un carrer" +
        " d'aparcament regulat (zona blava), amb la tarifa, el temps màxim d'estacionament" +
        " i si la regulació està activa en eixe moment.",
    },
  },
};

// Localized card title for an automation, falling back to the backend English displayName.
function automationDisplayName(a: { key: string; displayName: string }, lang: Lang): string {
  return AUTOMATION_I18N[a.key]?.[lang]?.displayName ?? a.displayName;
}

// Localized card description for an automation, falling back to the backend English description.
function automationDescription(a: { key: string; description: string }, lang: Lang): string {
  return AUTOMATION_I18N[a.key]?.[lang]?.description ?? a.description;
}

// Maps a catalog definition key to the existing Automations sub-tab that configures it.
const AUTOMATION_SUBTAB: Record<
  string,
  | "reminders"
  | "referral"
  | "operatingHours"
  | "orderCutoff"
  | "batch"
  | "survey"
  | "scheduledAnnouncements"
  | "appointmentReminders"
  | "vacationMode"
  | "ownerAlerts"
> = {
  "daily-reminder": "reminders",
  "operating-hours": "operatingHours",
  "referral-campaign": "referral",
  "order-cutoff": "orderCutoff",
  "batch-preorder": "batch",
  survey: "survey",
  "scheduled-announcements": "scheduledAnnouncements",
  "appointment-reminders": "appointmentReminders",
  "vacation-mode": "vacationMode",
  "owner-activity-alerts": "ownerAlerts",
};

// Renders a single automation config field from its schema descriptor. `templates` feeds the
// TEMPLATE picker (the bot's Meta-approved templates); other field types ignore it.
function AutomationField({
  field,
  value,
  onChange,
  templates,
}: {
  field: AutomationConfigField;
  value: unknown;
  onChange: (v: unknown) => void;
  templates?: MessageTemplate[];
}) {
  if (field.type === "TEMPLATE") {
    const text = value === null || value === undefined ? "" : String(value);
    const approved = templates ?? [];
    // Keep a saved name selectable even if it no longer shows as approved (e.g. paused at Meta).
    const orphaned = text !== "" && !approved.some((t) => t.name === text);
    return (
      <div>
        <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{field.label}</label>
        <select
          value={text}
          onChange={(e) => onChange(e.target.value === "" ? null : e.target.value)}
          className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100"
        >
          <option value="">—</option>
          {orphaned && <option value={text}>{text}</option>}
          {approved.map((t) => (
            <option key={`${t.name}:${t.language ?? ""}`} value={t.name}>
              {t.name}
              {t.language ? ` (${t.language})` : ""}
            </option>
          ))}
        </select>
        {field.help && <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{field.help}</p>}
      </div>
    );
  }
  if (field.type === "BOOLEAN") {
    return (
      <label className="flex items-center gap-2 cursor-pointer">
        <input
          type="checkbox"
          checked={Boolean(value)}
          onChange={(e) => onChange(e.target.checked)}
          className="accent-[#25D366]"
        />
        <span className="text-sm text-zinc-700 dark:text-zinc-200">{field.label}</span>
      </label>
    );
  }
  const text = value === null || value === undefined ? "" : String(value);
  if (field.type === "INTEGER") {
    return (
      <div>
        <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{field.label}</label>
        <input
          type="number"
          min={field.min ?? undefined}
          max={field.max ?? undefined}
          value={text}
          onChange={(e) => onChange(e.target.value === "" ? null : Number(e.target.value))}
          className="w-24 border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
        />
        {field.help && <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{field.help}</p>}
      </div>
    );
  }
  if (field.type === "DATE") {
    return (
      <div>
        <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{field.label}</label>
        <input
          type="date"
          value={text}
          onChange={(e) => onChange(e.target.value === "" ? null : e.target.value)}
          className="w-44 border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
        />
        {field.help && <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{field.help}</p>}
      </div>
    );
  }
  return (
    <div>
      <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{field.label}</label>
      <input
        type="text"
        value={text}
        onChange={(e) => onChange(e.target.value)}
        className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
      />
      {field.help && <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{field.help}</p>}
    </div>
  );
}

// "Suggest a new automation" intake — the second half of "+ Add automation". Files a request the
// platform reviews; if accepted it's built once and offered to other bots in the same category.
type AutomationRequestItem = {
  id: string;
  description: string;
  status: "PENDING" | "ACCEPTED" | "REJECTED";
  createdAt: string;
};

// The Surveys automation panel: lists the bot's WhatsApp Flow surveys with edit/delete, plus a
// builder to author one. Saving publishes the flow on the bot's WABA (no WhatsApp Manager
// involved); deleting retires the flow.
type SurveyQuestionForm = {
  label: string;
  type: "TEXT" | "SINGLE_CHOICE" | "MULTI_CHOICE";
  required: boolean;
  optionsText: string; // one option per line; ignored for TEXT questions
};

type SurveyForm = {
  name: string;
  enabled: boolean;
  triggerCommand: string;
  ctaText: string;
  headerText: string;
  bodyText: string;
  questions: SurveyQuestionForm[];
};

type SurveyItem = SurveyForm & { id: string; published: boolean };

type SurveyApiQuestion = { label: string; type: string; required: boolean; options: string[] };
type SurveyApiItem = {
  id: string;
  name: string;
  enabled: boolean;
  triggerCommand: string;
  ctaText: string;
  headerText: string | null;
  bodyText: string;
  published: boolean;
  questions: SurveyApiQuestion[];
};

function surveyFromApi(s: SurveyApiItem): SurveyItem {
  return {
    id: s.id,
    name: s.name ?? "",
    enabled: Boolean(s.enabled),
    triggerCommand: s.triggerCommand ?? "/encuesta",
    ctaText: s.ctaText ?? "Empezar",
    headerText: s.headerText ?? "",
    bodyText: s.bodyText ?? "",
    published: Boolean(s.published),
    questions: (s.questions ?? []).map((q) => ({
      label: q.label,
      type: q.type as SurveyQuestionForm["type"],
      required: Boolean(q.required),
      optionsText: (q.options ?? []).join("\n"),
    })),
  };
}

function surveyToApi(form: SurveyForm) {
  return {
    name: form.name,
    enabled: form.enabled,
    triggerCommand: form.triggerCommand,
    ctaText: form.ctaText,
    headerText: form.headerText,
    bodyText: form.bodyText,
    questions: form.questions.map((q) => ({
      label: q.label,
      type: q.type,
      required: q.required,
      options:
        q.type === "TEXT"
          ? []
          : q.optionsText
              .split("\n")
              .map((o) => o.trim())
              .filter(Boolean),
    })),
  };
}

const EMPTY_SURVEY_FORM: SurveyForm = {
  name: "",
  enabled: true,
  triggerCommand: "/encuesta",
  ctaText: "Empezar",
  headerText: "",
  bodyText: "",
  questions: [],
};

function SurveyPanel({ botId, onSaved }: { botId: string; onSaved: () => void }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const questionTypes: { value: SurveyQuestionForm["type"]; label: string }[] = [
    { value: "TEXT", label: t.surveyTypeText },
    { value: "SINGLE_CHOICE", label: t.surveyTypeSingle },
    { value: "MULTI_CHOICE", label: t.surveyTypeMulti },
  ];
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [surveys, setSurveys] = useState<SurveyItem[]>([]);
  // null = list view; "new" = creating; otherwise the id of the survey being edited.
  const [editing, setEditing] = useState<string | null>(null);
  const [form, setForm] = useState<SurveyForm>(EMPTY_SURVEY_FORM);

  const loadSurveys = useCallback(async () => {
    const res = await fetch(`/api/bots/${botId}/surveys`);
    if (res.ok) {
      const data: SurveyApiItem[] = await res.json();
      setSurveys(data.map(surveyFromApi));
    }
    setLoading(false);
  }, [botId]);

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    loadSurveys();
  }, [loadSurveys]);

  const openNew = () => {
    setForm(EMPTY_SURVEY_FORM);
    setMessage(null);
    setEditing("new");
  };

  const openEdit = (s: SurveyItem) => {
    setForm({ ...s });
    setMessage(null);
    setEditing(s.id);
  };

  const backToList = () => {
    setEditing(null);
    setMessage(null);
  };

  const updateQuestion = (index: number, patch: Partial<SurveyQuestionForm>) => {
    setForm((f) => ({
      ...f,
      questions: f.questions.map((q, i) => (i === index ? { ...q, ...patch } : q)),
    }));
  };

  const moveQuestion = (index: number, delta: number) => {
    setForm((f) => {
      const target = index + delta;
      if (target < 0 || target >= f.questions.length) return f;
      const next = [...f.questions];
      [next[index], next[target]] = [next[target], next[index]];
      return { ...f, questions: next };
    });
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setMessage(null);
    const isNew = editing === "new";
    const res = await fetch(
      isNew ? `/api/bots/${botId}/surveys` : `/api/bots/${botId}/surveys/${editing}`,
      {
        method: isNew ? "POST" : "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(surveyToApi(form)),
      },
    );
    if (res.ok) {
      const saved: SurveyApiItem = await res.json();
      await loadSurveys();
      setEditing(null);
      setMessage({
        kind: "ok",
        text: saved.published ? t.surveySavedPublished : t.surveySavedNoQuestions,
      });
      onSaved();
    } else {
      const data = await res.json().catch(() => null);
      setMessage({ kind: "err", text: data?.error || t.surveySaveError });
    }
    setSaving(false);
  };

  const handleDelete = async (s: SurveyItem) => {
    if (!window.confirm(t.surveyDeleteConfirm)) return;
    setMessage(null);
    const res = await fetch(`/api/bots/${botId}/surveys/${s.id}`, { method: "DELETE" });
    if (res.ok) {
      await loadSurveys();
      onSaved();
    } else {
      const data = await res.json().catch(() => null);
      setMessage({ kind: "err", text: data?.error || t.surveyDeleteError });
    }
  };

  if (loading) {
    return (
      <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 mb-6 text-sm text-zinc-500 dark:text-zinc-400">
        {t.surveyLoading}
      </div>
    );
  }

  // ── List view ──────────────────────────────────────────────────────────────
  if (editing === null) {
    return (
      <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6">
        <div className="flex items-start justify-between gap-2">
          <div>
            <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{t.surveyTitle}</h2>
            <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.surveyDescription}</p>
          </div>
          <button
            type="button"
            onClick={openNew}
            className="shrink-0 text-sm bg-[#25D366] text-[#052e16] font-medium px-3 py-1.5 rounded-lg hover:bg-[#1ebe5d] transition-colors"
          >
            {t.surveyNew}
          </button>
        </div>

        {message && (
          <p className={`text-sm ${message.kind === "ok" ? "text-green-700 dark:text-green-400" : "text-red-500"}`}>
            {message.text}
          </p>
        )}

        {surveys.length === 0 ? (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.surveyListEmpty}</p>
        ) : (
          <div className="space-y-3">
            {surveys.map((s) => (
              <div
                key={s.id}
                className="border border-zinc-200 dark:border-zinc-700 rounded-lg p-4 flex flex-wrap items-center gap-3"
              >
                <div className="flex-1 min-w-[180px]">
                  <div className="flex items-center gap-2">
                    <span className="font-medium text-zinc-900 dark:text-zinc-100">{s.name || s.triggerCommand}</span>
                    <span className={statusPillClass(s.enabled)}>
                      {s.enabled ? t.statusOn : t.statusOff}
                    </span>
                    <span className={statusPillClass(s.published)}>
                      {s.published ? t.surveyPublished : t.surveyNotPublished}
                    </span>
                  </div>
                  <p className="text-sm text-zinc-500 dark:text-zinc-400 mt-0.5">
                    {s.triggerCommand} · {s.questions.length} {t.surveyQuestionsWord}
                  </p>
                </div>
                <div className="flex items-center gap-3">
                  <button
                    type="button"
                    onClick={() => openEdit(s)}
                    className="text-sm font-medium text-green-700 dark:text-[#25D366] hover:underline"
                  >
                    {t.surveyEditAction}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleDelete(s)}
                    className="text-sm font-medium text-red-600 hover:text-red-700 dark:text-red-400 dark:hover:text-red-300"
                  >
                    {t.surveyDeleteAction}
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    );
  }

  // ── Editor view ────────────────────────────────────────────────────────────
  return (
    <form
      onSubmit={handleSave}
      className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6"
    >
      <div>
        <button
          type="button"
          onClick={backToList}
          className="text-sm font-medium text-zinc-500 dark:text-zinc-400 hover:text-zinc-800 dark:hover:text-zinc-200 mb-2"
        >
          {t.surveyBack}
        </button>
        <h2 className="font-semibold text-zinc-900 dark:text-zinc-100">{t.surveyTitle}</h2>
      </div>

      <label className="flex items-center gap-2 cursor-pointer">
        <input
          type="checkbox"
          checked={form.enabled}
          onChange={(e) => setForm((f) => ({ ...f, enabled: e.target.checked }))}
          className="accent-[#25D366]"
        />
        <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.surveyEnable}</span>
      </label>

      <div className="grid gap-4 sm:grid-cols-2">
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.surveyName}</label>
          <input
            type="text"
            value={form.name}
            onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
            placeholder={t.surveyNamePlaceholder}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
        </div>
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.surveyTriggerCommand}
          </label>
          <input
            type="text"
            value={form.triggerCommand}
            onChange={(e) => setForm((f) => ({ ...f, triggerCommand: e.target.value }))}
            placeholder="/encuesta"
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
          <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.surveyTriggerCommandHelp}</p>
        </div>
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.surveyCtaLabel}</label>
          <input
            type="text"
            value={form.ctaText}
            onChange={(e) => setForm((f) => ({ ...f, ctaText: e.target.value }))}
            placeholder="Empezar"
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
        </div>
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.surveyHeaderLabel}
          </label>
          <input
            type="text"
            value={form.headerText}
            onChange={(e) => setForm((f) => ({ ...f, headerText: e.target.value }))}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
        </div>
        <div className="sm:col-span-2">
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.surveyBodyLabel}</label>
          <input
            type="text"
            value={form.bodyText}
            onChange={(e) => setForm((f) => ({ ...f, bodyText: e.target.value }))}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
        </div>
      </div>

      <div className="space-y-3">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-semibold text-zinc-900 dark:text-zinc-100">{t.surveyQuestions}</h3>
          <button
            type="button"
            onClick={() =>
              setForm((f) =>
                f.questions.length >= 8
                  ? f
                  : {
                      ...f,
                      questions: [
                        ...f.questions,
                        { label: "", type: "TEXT", required: false, optionsText: "" },
                      ],
                    },
              )
            }
            className="text-sm font-medium text-green-700 dark:text-[#25D366] hover:underline"
          >
            {t.surveyAddQuestion}
          </button>
        </div>
        {form.questions.length === 0 && (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.surveyNoQuestions}</p>
        )}
        {form.questions.map((q, i) => (
          <div key={i} className="border border-zinc-200 dark:border-zinc-700 rounded-lg p-4 space-y-3">
            <div className="flex items-center gap-2">
              <span className="text-xs font-semibold text-zinc-500 dark:text-zinc-400">{i + 1}.</span>
              <input
                type="text"
                value={q.label}
                onChange={(e) => updateQuestion(i, { label: e.target.value })}
                placeholder={t.surveyQuestionPlaceholder}
                maxLength={80}
                className="flex-1 border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
              />
              <button
                type="button"
                onClick={() => moveQuestion(i, -1)}
                disabled={i === 0}
                className="text-zinc-500 dark:text-zinc-400 hover:text-zinc-700 dark:hover:text-zinc-200 disabled:opacity-30"
                aria-label="Move up"
              >
                ↑
              </button>
              <button
                type="button"
                onClick={() => moveQuestion(i, 1)}
                disabled={i === form.questions.length - 1}
                className="text-zinc-500 dark:text-zinc-400 hover:text-zinc-700 dark:hover:text-zinc-200 disabled:opacity-30"
                aria-label="Move down"
              >
                ↓
              </button>
              <button
                type="button"
                onClick={() =>
                  setForm((f) => ({ ...f, questions: f.questions.filter((_, j) => j !== i) }))
                }
                className="text-red-400 hover:text-red-600 dark:hover:text-red-400"
                aria-label="Remove question"
              >
                ✕
              </button>
            </div>
            <div className="flex flex-wrap items-center gap-4">
              <select
                value={q.type}
                onChange={(e) =>
                  updateQuestion(i, { type: e.target.value as SurveyQuestionForm["type"] })
                }
                className="border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
              >
                {questionTypes.map((tpe) => (
                  <option key={tpe.value} value={tpe.value}>
                    {tpe.label}
                  </option>
                ))}
              </select>
              <label className="flex items-center gap-2 cursor-pointer text-sm text-zinc-700 dark:text-zinc-200">
                <input
                  type="checkbox"
                  checked={q.required}
                  onChange={(e) => updateQuestion(i, { required: e.target.checked })}
                  className="accent-[#25D366]"
                />
                {t.surveyRequired}
              </label>
            </div>
            {q.type !== "TEXT" && (
              <div>
                <label className="block text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-1">
                  {t.surveyOptionsLabel}
                </label>
                <textarea
                  value={q.optionsText}
                  onChange={(e) => updateQuestion(i, { optionsText: e.target.value })}
                  rows={3}
                  placeholder={t.surveyOptionsPlaceholder}
                  className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                />
              </div>
            )}
          </div>
        ))}
      </div>

      {message && (
        <p className={`text-sm ${message.kind === "ok" ? "text-green-700 dark:text-green-400" : "text-red-500"}`}>
          {message.text}
        </p>
      )}

      <button
        type="submit"
        disabled={saving}
        className="bg-[#25D366] text-[#052e16] font-medium px-5 py-2.5 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-60"
      >
        {saving ? t.surveySaving : t.surveySave}
      </button>
    </form>
  );
}

function SuggestAutomation({ botId }: { botId: string }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [text, setText] = useState("");
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [requests, setRequests] = useState<AutomationRequestItem[]>([]);

  const loadRequests = useCallback(async () => {
    const res = await fetch(`/api/bots/${botId}/automations/requests`);
    if (res.ok) {
      const data = await res.json();
      if (Array.isArray(data)) setRequests(data);
    }
  }, [botId]);

  useEffect(() => {
    // Async fetch-on-mount that sets state only after the request resolves.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    loadRequests();
  }, [loadRequests]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!text.trim()) return;
    setSaving(true);
    setMessage(null);
    const res = await fetch(`/api/bots/${botId}/automations/requests`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ description: text.trim() }),
    });
    setSaving(false);
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      setMessage({ kind: "err", text: data?.error || t.suggestFailed });
      return;
    }
    setText("");
    setMessage({ kind: "ok", text: t.suggestSubmitted });
    loadRequests();
  }

  const statusStyle: Record<string, string> = {
    PENDING: "bg-amber-100 dark:bg-amber-900/40 text-amber-700 dark:text-amber-300",
    ACCEPTED: "bg-green-100 dark:bg-green-900/40 text-green-700 dark:text-green-300",
    REJECTED: "bg-zinc-100 dark:bg-zinc-800 text-zinc-500 dark:text-zinc-400",
  };

  return (
    <form onSubmit={submit} className="bg-white dark:bg-zinc-900 rounded-xl border border-dashed border-zinc-200 dark:border-zinc-700 p-6 space-y-3 mb-6">
      <div>
        <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{t.suggestTitle}</h2>
        <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.suggestDesc}</p>
      </div>
      <textarea
        value={text}
        onChange={(e) => setText(e.target.value)}
        rows={3}
        aria-label={t.suggestTitle}
        placeholder={t.suggestPlaceholder}
        className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
      />
      {message && (
        <p className={`text-sm ${message.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"}`}>
          {message.text}
        </p>
      )}
      <button
        type="submit"
        disabled={saving || !text.trim()}
        className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
      >
        {saving ? t.suggestSubmitting : t.suggestSubmit}
      </button>

      {requests.length > 0 && (
        <div className="pt-4 border-t border-zinc-100 dark:border-zinc-800">
          <h3 className="text-xs font-semibold uppercase tracking-wide text-zinc-500 dark:text-zinc-400 mb-2">
            {t.suggestYours}
          </h3>
          <ul className="space-y-2">
            {requests.map((r) => (
              <li key={r.id} className="flex items-start justify-between gap-3 text-sm">
                <span className="text-zinc-700 dark:text-zinc-200">{r.description}</span>
                <span
                  className={`shrink-0 text-xs px-2 py-0.5 rounded-full ${
                    statusStyle[r.status] ?? "bg-zinc-100 dark:bg-zinc-800 text-zinc-500 dark:text-zinc-400"
                  }`}
                >
                  {r.status === "PENDING"
                    ? t.statusPending
                    : r.status === "ACCEPTED"
                      ? t.statusAccepted
                      : r.status === "REJECTED"
                        ? t.statusRejected
                        : r.status}
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </form>
  );
}

// Generic, schema-driven config form for any automation that declares a configSchema. Posts the
// value map to the backend and calls onSaved() to refresh. Replaces bespoke per-automation panels.
function AutomationConfigForm({
  botId,
  item,
  onSaved,
}: {
  botId: string;
  item: AutomationCatalogItem;
  onSaved: () => void;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [values, setValues] = useState<Record<string, unknown>>(() => ({ ...item.config }));
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [approvedTemplates, setApprovedTemplates] = useState<MessageTemplate[]>([]);

  // Reseed when the selected automation changes (catalog refresh or sub-tab switch).
  useEffect(() => {
    setValues({ ...item.config });
    setMessage(null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [item.key, JSON.stringify(item.config)]);

  // TEMPLATE fields pick from the bot's Meta-approved templates; fetch them once per automation.
  const needsTemplates = item.configSchema.some((f) => f.type === "TEMPLATE");
  useEffect(() => {
    if (!needsTemplates) return;
    let cancelled = false;
    (async () => {
      const res = await fetch(`/api/bots/${botId}/templates`);
      if (!res.ok || cancelled) return;
      const data: MessageTemplate[] = await res.json();
      if (!cancelled) {
        setApprovedTemplates(
          (data ?? []).filter((t) => (t.status ?? "").toUpperCase() === "APPROVED"),
        );
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [botId, item.key, needsTemplates]);

  // Picking a template also fills a sibling language field (Meta sends are template+language
  // pairs, so a mismatched language would fail the send).
  function setField(field: AutomationConfigField, v: unknown) {
    setValues((prev) => {
      const next = { ...prev, [field.key]: v };
      if (field.type === "TEMPLATE" && typeof v === "string") {
        const languageKey = `${field.key.replace(/Name$/, "")}Language`;
        const picked = approvedTemplates.find((t) => t.name === v);
        if (picked?.language && item.configSchema.some((f) => f.key === languageKey)) {
          next[languageKey] = picked.language;
        }
      }
      return next;
    });
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setSaving(true);
    setMessage(null);
    const res = await fetch(`/api/bots/${botId}/automations/${item.key}/config`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(values),
    });
    setSaving(false);
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      setMessage({ kind: "err", text: data?.error || t.saveFailed });
      return;
    }
    setMessage({ kind: "ok", text: t.savedOk });
    onSaved();
  }

  return (
    <form
      onSubmit={submit}
      className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6"
    >
      <div>
        <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{automationDisplayName(item, lang)}</h2>
        <p className="text-sm text-zinc-500 dark:text-zinc-400">{automationDescription(item, lang)}</p>
      </div>
      {item.configSchema.map((field) => (
        <AutomationField
          key={field.key}
          field={field}
          value={values[field.key]}
          onChange={(v) => setField(field, v)}
          templates={approvedTemplates}
        />
      ))}
      {message && (
        <p className={`text-sm ${message.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"}`}>
          {message.text}
        </p>
      )}
      <button
        type="submit"
        disabled={saving}
        className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
      >
        {saving ? t.saving : t.saveChanges}
      </button>
    </form>
  );
}

// Operating-hours schedule (Monday-first). DayOfWeek names match the backend's java.time.DayOfWeek.
const WEEKDAYS = [
  "MONDAY",
  "TUESDAY",
  "WEDNESDAY",
  "THURSDAY",
  "FRIDAY",
  "SATURDAY",
  "SUNDAY",
] as const;
type Weekday = (typeof WEEKDAYS)[number];
type DayForm = { open: boolean; from: string; to: string };

// Parses a euros price the owner typed ("10", "10.5", "10,50") into integer cents for the API.
// Blank/invalid → null, meaning "no per-dish price" (the bot falls back to its flat ración price).
function eurosToMinor(euros: string | undefined): number | null {
  if (!euros) return null;
  const normalized = euros.trim().replace(",", ".");
  if (normalized === "") return null;
  const value = Number(normalized);
  if (!Number.isFinite(value) || value <= 0) return null;
  return Math.round(value * 100);
}

// Suggested starting template for a kitchen the owner hasn't configured yet: weekdays open, weekend
// closed. Overwritten by the bot's saved schedule when one exists.
function defaultDays(): Record<Weekday, DayForm> {
  const out = {} as Record<Weekday, DayForm>;
  for (const d of WEEKDAYS) {
    const weekend = d === "SATURDAY" || d === "SUNDAY";
    out[d] = { open: !weekend, from: "09:00", to: "18:00" };
  }
  return out;
}

interface MessageTemplate {
  id: string | null;
  name: string;
  status: string | null;
  category: string | null;
  language: string | null;
  bodyText?: string | null;
  headerText?: string | null;
  footerText?: string | null;
  bodyExamples?: string[];
  quickReplyButtons?: string[];
  unsubscribeButtonIndex?: number;
  buttonActions?: { type: string; param: number | null }[];
  // "TEXT" | "IMAGE" | null — the header component's format on Meta.
  headerFormat?: string | null;
  // True when the platform stores the image (renderable via the header-image endpoint).
  hasHeaderImage?: boolean;
}

// A quick-reply button row in the editor: label + the action it fires when tapped.
type TemplateButtonRow = { label: string; action: string; param: number | null };
const BUTTON_ACTIONS = ["AI", "OPT_OUT", "ASK_QUANTITY", "PLEDGE"] as const;

// Meta only allows editing a template that is APPROVED, REJECTED or PAUSED (not while in review).
const EDITABLE_TEMPLATE_STATUSES = new Set(["APPROVED", "REJECTED", "PAUSED"]);

const E164_REGEX = /^\+[1-9]\d{1,14}$/;

const TEMPLATE_CATEGORIES = ["MARKETING", "UTILITY", "AUTHENTICATION"] as const;
const TEMPLATE_LANGUAGES = ["es_ES", "en_US", "es_MX", "pt_BR", "en_GB"] as const;
const TEMPLATE_NAME_REGEX = /^[a-z0-9_]+$/;

// Canonical "Unsubscribe" quick-reply label per language (≤25 chars, as Meta requires). Chosen so
// the backend's MarketingOptOutKeywords.isUnsubscribeButtonLabel recognises it as the opt-out button.
function unsubscribeButtonLabel(language: string): string {
  if (language.startsWith("es")) return "Cancelar suscripción";
  if (language.startsWith("pt")) return "Cancelar inscrição";
  return "Unsubscribe";
}

// "Other amount" quick-reply label per language (≤25 chars). Chosen so the backend recognises it
// as the batch "choose another quantity" button.
function otherAmountButtonLabel(language: string): string {
  if (language.startsWith("es")) return "Otra cantidad";
  if (language.startsWith("pt")) return "Outra quantidade";
  return "Other amount";
}

// "Pledge N" quick-reply label per language (≤25 chars).
function pledgeButtonLabel(language: string, qty: number): string {
  if (language.startsWith("es")) return `Pedir ${qty} ${qty === 1 ? "ración" : "raciones"}`;
  if (language.startsWith("pt")) return `Pedir ${qty}`;
  return `Order ${qty}`;
}

// The default label suggested for a button when its action is picked, in the template's language.
// It's only a starting point — the operator can edit any label freely. Returns null for AI, where
// there is no sensible default and the operator types the label from scratch.
function derivedButtonLabel(action: string, param: number | null, language: string): string | null {
  if (action === "OPT_OUT") return unsubscribeButtonLabel(language);
  if (action === "ASK_QUANTITY") return otherAmountButtonLabel(language);
  if (action === "PLEDGE") return pledgeButtonLabel(language, param ?? 1);
  return null;
}

const TEMPLATE_BUTTON_MAX = 3;
const TEMPLATE_BUTTON_LABEL_MAX = 25;

const templatesI18n = {
  en: {
    tab: "Templates",
    heading: "Message templates",
    intro:
      "Templates are pre-approved messages required to start conversations outside WhatsApp's 24-hour window (e.g. reminders, confirmations, updates). New templates are reviewed by Meta before they can be used.",
    wabaLabel: "WhatsApp Business Account ID",
    wabaHint:
      "Required to manage templates. Set automatically when you connect WhatsApp. To change it, use the account that holds this assistant’s connected number (WhatsApp Manager → Account settings).",
    wabaPlaceholder: "e.g. 102290129340398",
    save: "Save",
    saved: "Saved",
    wabaMissing:
      "Add your WhatsApp Business Account ID above to create and list templates.",
    createHeading: "Create a template",
    name: "Name",
    namePlaceholder: "appointment_reminder",
    nameHint: "Lowercase letters, digits and underscores only.",
    nameInvalid: "Name must be lowercase letters, digits and underscores.",
    category: "Category",
    language: "Language",
    body: "Body",
    bodyPlaceholder: "Hi {{1}}, this is a reminder about {{2}}.",
    bodyHint: "Use {{1}}, {{2}} for variables filled in when sending.",
    examples: "Example values",
    examplesHint:
      "One sample per variable, in order (e.g. Maria, your appointment). Required by Meta when the body has {{1}}/{{2}} — without them the template is rejected.",
    header: "Header (optional)",
    headerTypeText: "Text",
    headerTypeImage: "Image",
    headerImageHint:
      "JPEG or PNG, up to 5 MB. Shown as a banner above the message. The image is fixed per template — every send uses it.",
    headerImageCurrent: "Current image kept — choose a file to replace it.",
    headerImageRequired: "Choose an image for the header (JPEG or PNG).",
    headerImageUploadError: "Could not upload the header image.",
    footer: "Footer (optional)",
    authIntro:
      "One-time-code template. WhatsApp writes the message itself (“<code> is your verification code…”), so you only choose the settings below.",
    authExpiry: "Code validity (minutes, 1–90)",
    authButton: "Copy-code button label",
    authButtonHint: "Up to 25 characters. Leave empty for the default.",
    authSecurity: "Add the security recommendation (“don't share this code”)",
    unsubBtn: "Add a one-tap “Unsubscribe” button",
    unsubBtnHint:
      "Recommended for marketing. Lets recipients opt out of announcements in one tap — Meta expects an easy opt-out on marketing messages.",
    buttonsLabel: "Quick-reply buttons (optional)",
    buttonsHint: "Up to 3 tappable buttons, each ≤25 characters. For marketing, add an Unsubscribe button. For batch pre-orders, add an “Other amount” button so customers can pledge any quantity.",
    buttonPlaceholder: "Button label",
    addButton: "+ Add button",
    addUnsubChip: "Unsubscribe",
    addOtherAmountChip: "Other amount",
    actionLabel: "Action on tap",
    actionPledgeQty: "Rations",
    actionNames: {
      AI: "Let the AI handle it",
      OPT_OUT: "Unsubscribe",
      ASK_QUANTITY: "Ask quantity",
      PLEDGE: "Pledge a fixed amount",
    } as Record<string, string>,
    create: "Create template",
    creating: "Creating…",
    created: "Template submitted for review.",
    editLabel: "Edit",
    editingHeading: "Edit template",
    editHint: "Name and language can't be changed. Saving submits the edit for Meta review; the current approved version keeps sending until it's approved.",
    saveChanges: "Save changes",
    saving: "Saving…",
    edited: "Edit submitted for review.",
    cancelEdit: "Cancel",
    listHeading: "Your templates",
    refresh: "Refresh",
    none: "No templates yet.",
    loadError: "Could not load templates.",
    deleteLabel: "Delete",
    deleteConfirm: "Delete template",
    rtHeading: "Send as template (optional)",
    rtHint:
      "Without a template, reminders only reach customers active in the last 24h. With an approved template, they reach everyone. Leave the name blank to use free-form text.",
    rtName: "Template name",
    rtNameHint: "An APPROVED template on this bot's WABA (see the Templates tab).",
    rtParams: "Variable values",
    rtParamsHint: "Comma-separated, in order. Use {{name}} for the customer's name and {{feed}} for today's value from the feed URL below.",
    rtMenuHeading: "Weekly values (fills {{feed}})",
    rtMenuHint: "Set each day's value once; the reminder uses the matching weekday automatically — no daily edits. Leave a day blank to skip it (or fall back to the feed URL below).",
    rtMenuValuePlaceholder: "Value",
    rtOverridesHeading: "Date overrides (specials)",
    rtOverridesHint: "Override a specific date (e.g. a holiday or special). Wins over the weekly value for that date only.",
    rtAddOverride: "+ Add date",
    rtFeed: "Daily value feed URL (optional fallback)",
    rtFeedHint: "Used only when there is no weekly value for the day. If a slot is {{feed}}, ExpressAI GETs this URL at send time and uses the response (plain text) as that value. Must be a public https URL you control; if it fails or is empty that day, the reminder is skipped.",
    weekdayNames: {
      MONDAY: "Monday", TUESDAY: "Tuesday", WEDNESDAY: "Wednesday", THURSDAY: "Thursday",
      FRIDAY: "Friday", SATURDAY: "Saturday", SUNDAY: "Sunday",
    } as Record<string, string>,
  },
  es: {
    tab: "Plantillas",
    heading: "Plantillas de mensaje",
    intro:
      "Las plantillas son mensajes pre-aprobados necesarios para iniciar conversaciones fuera de la ventana de 24 horas de WhatsApp (p. ej. recordatorios, confirmaciones, avisos). Meta revisa las plantillas nuevas antes de poder usarlas.",
    wabaLabel: "ID de la Cuenta de WhatsApp Business",
    wabaHint:
      "Necesario para gestionar plantillas. Se rellena automáticamente al conectar WhatsApp. Para cambiarlo, usa la cuenta que contiene el número conectado de este asistente (WhatsApp Manager → Configuración de la cuenta).",
    wabaPlaceholder: "p. ej. 102290129340398",
    save: "Guardar",
    saved: "Guardado",
    wabaMissing:
      "Añade arriba el ID de tu Cuenta de WhatsApp Business para crear y listar plantillas.",
    createHeading: "Crear una plantilla",
    name: "Nombre",
    namePlaceholder: "recordatorio_cita",
    nameHint: "Solo minúsculas, dígitos y guiones bajos.",
    nameInvalid: "El nombre solo puede tener minúsculas, dígitos y guiones bajos.",
    category: "Categoría",
    language: "Idioma",
    body: "Cuerpo",
    bodyPlaceholder: "Hola {{1}}, te recordamos sobre {{2}}.",
    bodyHint: "Usa {{1}}, {{2}} para variables que se rellenan al enviar.",
    examples: "Valores de ejemplo",
    examplesHint:
      "Un ejemplo por variable, en orden (p. ej. María, tu cita). Meta los exige cuando el cuerpo tiene {{1}}/{{2}} — sin ellos la plantilla se rechaza.",
    header: "Encabezado (opcional)",
    headerTypeText: "Texto",
    headerTypeImage: "Imagen",
    headerImageHint:
      "JPEG o PNG, hasta 5 MB. Se muestra como banner encima del mensaje. La imagen es fija por plantilla — todos los envíos la usan.",
    headerImageCurrent: "Se mantiene la imagen actual — elige un archivo para reemplazarla.",
    headerImageRequired: "Elige una imagen para el encabezado (JPEG o PNG).",
    headerImageUploadError: "No se pudo subir la imagen del encabezado.",
    footer: "Pie (opcional)",
    authIntro:
      "Plantilla de código de un solo uso. WhatsApp redacta el mensaje (“<código> es tu código de verificación…”), así que solo eliges los ajustes de abajo.",
    authExpiry: "Validez del código (minutos, 1–90)",
    authButton: "Texto del botón de copiar código",
    authButtonHint: "Hasta 25 caracteres. Déjalo vacío para usar el predeterminado.",
    authSecurity: "Añadir la recomendación de seguridad (“no compartas este código”)",
    unsubBtn: "Añadir un botón de baja con un toque",
    unsubBtnHint:
      "Recomendado para marketing. Permite a los destinatarios darse de baja de los avisos con un toque — Meta espera una baja fácil en los mensajes de marketing.",
    buttonsLabel: "Botones de respuesta rápida (opcional)",
    buttonsHint: "Hasta 3 botones, cada uno ≤25 caracteres. Para marketing, añade un botón de baja. Para pre-pedidos por lote, añade un botón “Otra cantidad” para que los clientes pidan cualquier cantidad.",
    buttonPlaceholder: "Texto del botón",
    addButton: "+ Añadir botón",
    addUnsubChip: "Baja",
    addOtherAmountChip: "Otra cantidad",
    actionLabel: "Acción al pulsar",
    actionPledgeQty: "Raciones",
    actionNames: {
      AI: "Que lo gestione la IA",
      OPT_OUT: "Dar de baja",
      ASK_QUANTITY: "Preguntar cantidad",
      PLEDGE: "Pedido de cantidad fija",
    } as Record<string, string>,
    create: "Crear plantilla",
    creating: "Creando…",
    created: "Plantilla enviada a revisión.",
    editLabel: "Editar",
    editingHeading: "Editar plantilla",
    editHint: "El nombre y el idioma no se pueden cambiar. Al guardar se envía la edición a revisión de Meta; la versión aprobada actual se sigue enviando hasta que se apruebe.",
    saveChanges: "Guardar cambios",
    saving: "Guardando…",
    edited: "Edición enviada a revisión.",
    cancelEdit: "Cancelar",
    listHeading: "Tus plantillas",
    refresh: "Actualizar",
    none: "Aún no hay plantillas.",
    loadError: "No se pudieron cargar las plantillas.",
    deleteLabel: "Eliminar",
    deleteConfirm: "Eliminar plantilla",
    rtHeading: "Enviar como plantilla (opcional)",
    rtHint:
      "Sin plantilla, los recordatorios solo llegan a clientes activos en las últimas 24h. Con una plantilla aprobada, llegan a todos. Deja el nombre vacío para usar texto libre.",
    rtName: "Nombre de la plantilla",
    rtNameHint: "Una plantilla APROBADA en la WABA de este bot (ver pestaña Plantillas).",
    rtParams: "Valores de las variables",
    rtParamsHint: "Separados por comas, en orden. Usa {{name}} para el nombre del cliente y {{feed}} para el valor de hoy desde la URL de abajo.",
    rtMenuHeading: "Valores semanales (rellena {{feed}})",
    rtMenuHint: "Configura el valor de cada día una sola vez; el recordatorio usa el día de la semana correspondiente automáticamente — sin ediciones diarias. Deja un día en blanco para omitirlo (o usar la URL del feed de abajo).",
    rtMenuValuePlaceholder: "Valor",
    rtOverridesHeading: "Excepciones por fecha (especiales)",
    rtOverridesHint: "Sobrescribe una fecha concreta (p. ej. un festivo o especial). Tiene prioridad sobre el valor semanal solo para esa fecha.",
    rtAddOverride: "+ Añadir fecha",
    rtFeed: "URL del feed de valor diario (alternativa opcional)",
    rtFeedHint: "Se usa solo cuando no hay valor semanal para el día. Si un campo es {{feed}}, ExpressAI hace GET a esta URL al enviar y usa la respuesta (texto plano) como ese valor. Debe ser una URL https pública que controles; si falla o está vacía ese día, se omite el recordatorio.",
    weekdayNames: {
      MONDAY: "Lunes", TUESDAY: "Martes", WEDNESDAY: "Miércoles", THURSDAY: "Jueves",
      FRIDAY: "Viernes", SATURDAY: "Sábado", SUNDAY: "Domingo",
    } as Record<string, string>,
  },
  va: {
    tab: "Plantilles",
    heading: "Plantilles de missatge",
    intro:
      "Les plantilles són missatges preaprovats necessaris per a iniciar converses fora de la finestra de 24 hores de WhatsApp (p. ex. recordatoris, confirmacions, avisos). Meta revisa les plantilles noves abans de poder usar-les.",
    wabaLabel: "ID del Compte de WhatsApp Business",
    wabaHint:
      "Necessari per a gestionar plantilles. S'ompli automàticament en connectar WhatsApp. Per a canviar-lo, usa el compte que conté el número connectat d'este assistent (WhatsApp Manager → Configuració del compte).",
    wabaPlaceholder: "p. ex. 102290129340398",
    save: "Guardar",
    saved: "Guardat",
    wabaMissing:
      "Afig ací dalt l'ID del teu Compte de WhatsApp Business per a crear i llistar plantilles.",
    createHeading: "Crear una plantilla",
    name: "Nom",
    namePlaceholder: "recordatori_cita",
    nameHint: "Només minúscules, dígits i guions baixos.",
    nameInvalid: "El nom només pot tindre minúscules, dígits i guions baixos.",
    category: "Categoria",
    language: "Idioma",
    body: "Cos",
    bodyPlaceholder: "Hola {{1}}, et recordem {{2}}.",
    bodyHint: "Usa {{1}}, {{2}} per a variables que s'omplin en enviar.",
    examples: "Valors d'exemple",
    examplesHint:
      "Un exemple per variable, en orde (p. ex. Maria, la teua cita). Meta els exigix quan el cos té {{1}}/{{2}} — sense ells la plantilla es rebutja.",
    header: "Capçalera (opcional)",
    headerTypeText: "Text",
    headerTypeImage: "Imatge",
    headerImageHint:
      "JPEG o PNG, fins a 5 MB. Es mostra com a bàner damunt del missatge. La imatge és fixa per plantilla — tots els enviaments la usen.",
    headerImageCurrent: "Es manté la imatge actual — tria un fitxer per a reemplaçar-la.",
    headerImageRequired: "Tria una imatge per a la capçalera (JPEG o PNG).",
    headerImageUploadError: "No s'ha pogut pujar la imatge de la capçalera.",
    footer: "Peu (opcional)",
    authIntro:
      "Plantilla de codi d'un sol ús. WhatsApp redacta el missatge (“<codi> és el teu codi de verificació…”), així que només tries els ajustos de sota.",
    authExpiry: "Validesa del codi (minuts, 1–90)",
    authButton: "Text del botó de copiar codi",
    authButtonHint: "Fins a 25 caràcters. Deixa-ho buit per a usar el predeterminat.",
    authSecurity: "Afegir la recomanació de seguretat (“no comparteixes aquest codi”)",
    unsubBtn: "Afegir un botó de baixa amb un toc",
    unsubBtnHint:
      "Recomanat per a màrqueting. Permet als destinataris donar-se de baixa dels avisos amb un toc — Meta espera una baixa fàcil en els missatges de màrqueting.",
    buttonsLabel: "Botons de resposta ràpida (opcional)",
    buttonsHint: "Fins a 3 botons, cada un ≤25 caràcters. Per a màrqueting, afig un botó de baixa. Per a les precomandes en lot, afig el botó “Otra cantidad” perquè els clients demanen qualsevol quantitat.",
    buttonPlaceholder: "Text del botó",
    addButton: "+ Afegir botó",
    addUnsubChip: "Baixa",
    addOtherAmountChip: "Una altra quantitat",
    actionLabel: "Acció en tocar",
    actionPledgeQty: "Racions",
    actionNames: {
      AI: "Que ho gestione la IA",
      OPT_OUT: "Donar de baixa",
      ASK_QUANTITY: "Preguntar la quantitat",
      PLEDGE: "Comanda de quantitat fixa",
    } as Record<string, string>,
    create: "Crear plantilla",
    creating: "Creant…",
    created: "Plantilla enviada a revisió.",
    editLabel: "Editar",
    editingHeading: "Editar plantilla",
    editHint: "El nom i l'idioma no es poden canviar. En guardar, l'edició s'envia a revisió de Meta; la versió aprovada actual es continua enviant fins que s'aprove.",
    saveChanges: "Guardar els canvis",
    saving: "Guardant…",
    edited: "Edició enviada a revisió.",
    cancelEdit: "Cancel·lar",
    listHeading: "Les teues plantilles",
    refresh: "Actualitzar",
    none: "Encara no hi ha plantilles.",
    loadError: "No s'han pogut carregar les plantilles.",
    deleteLabel: "Eliminar",
    // Interpolated as `${deleteConfirm} "name"?` — a bare "Eliminar la plantilla “x”?" reads as a
    // fragment in Valencian, so the confirm question takes the "Vols …?" form used elsewhere.
    deleteConfirm: "Vols eliminar la plantilla",
    rtHeading: "Enviar com a plantilla (opcional)",
    rtHint:
      "Sense plantilla, els recordatoris només arriben als clients actius en les últimes 24h. Amb una plantilla aprovada, arriben a tots. Deixa el nom buit per a usar text lliure.",
    rtName: "Nom de la plantilla",
    rtNameHint: "Una plantilla APROVADA en la WABA d'este bot (veure la pestanya Plantilles).",
    rtParams: "Valors de les variables",
    rtParamsHint: "Separats per comes, en orde. Usa {{name}} per al nom del client i {{feed}} per al valor d'hui des de la URL de baix.",
    rtMenuHeading: "Valors setmanals (ompli {{feed}})",
    rtMenuHint: "Configura el valor de cada dia una sola vegada; el recordatori usa el dia de la setmana corresponent automàticament — sense edicions diàries. Deixa un dia en blanc per a ometre'l (o per a usar la URL del feed de baix).",
    rtMenuValuePlaceholder: "Valor",
    rtOverridesHeading: "Excepcions per data (especials)",
    rtOverridesHint: "Sobreescriu una data concreta (p. ex. un festiu o un especial). Té prioritat sobre el valor setmanal només per a eixa data.",
    rtAddOverride: "+ Afegir data",
    rtFeed: "URL del feed de valor diari (alternativa opcional)",
    rtFeedHint: "S'usa només quan no hi ha valor setmanal per al dia. Si un camp és {{feed}}, ExpressAI fa un GET a esta URL en enviar i usa la resposta (text pla) com a eixe valor. Ha de ser una URL https pública que controles; si falla o està buida eixe dia, s'omet el recordatori.",
    weekdayNames: {
      MONDAY: "Dilluns", TUESDAY: "Dimarts", WEDNESDAY: "Dimecres", THURSDAY: "Dijous",
      FRIDAY: "Divendres", SATURDAY: "Dissabte", SUNDAY: "Diumenge",
    } as Record<string, string>,
  },
};

export default function BotSettingsPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const router = useRouter();
  const [bot, setBot] = useState<Bot | null>(null);
  const [botError, setBotError] = useState(false);
  const [automationCatalog, setAutomationCatalog] = useState<AutomationCatalogItem[]>([]);
  // Which locked automation is mid-request, and which one has just been asked for. Keyed by
  // automation key rather than booleans so two teaser cards can't confuse each other's state.
  const [requestingAccess, setRequestingAccess] = useState<string | null>(null);
  const [accessRequested, setAccessRequested] = useState<string | null>(null);

  /** Asks us to provision a locked automation, reusing the same request queue as the free-text
   *  "suggest an automation" box — it already emails and already has a status list, so a teaser
   *  card needs no new plumbing, just a prefilled description naming what was asked for. */
  async function requestAutomationAccess(item: AutomationCatalogItem) {
    if (requestingAccess) return;
    setRequestingAccess(item.key);
    const res = await fetch(`/api/bots/${id}/automations/requests`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ description: `${t.automationRequestPrefix} ${item.displayName}` }),
    });
    setRequestingAccess(null);
    if (res.ok) setAccessRequested(item.key);
  }
  const [form, setForm] = useState({
    name: "",
    personality: "",
    avatarUrl: "",
    avatarMascot: "",
    avatarHair: "",
    avatarHairColor: "",
    avatarGlasses: "",
    brandBackground: "",
    brandText: "",
    brandAccent: "",
    replyMode: "ALL" as "ALL" | "SELF_ONLY" | "WHITELIST",
    whitelistNumbers: [] as string[],
    dailyMessageLimit: null as number | null,
    language: "es",
    timezone: "Europe/Madrid",
    category: "GENERAL",
    notificationEmail: "",
    emailAllowlist: [] as string[],
    businessWebsite: "",
    businessDescription: "",
    businessStreet: "",
    businessCity: "",
    businessPostalCode: "",
    businessPhone: "",
    businessInstagram: "",
    businessMapsUrl: "",
  });
  // The form as last loaded. Not `bot`: the website poll refreshes that without touching the form.
  const loadedForm = useRef<typeof form | null>(null);
  // What the last save sent, for the reload that follows it (not a parameter: fetchBot is also an onClick).
  const sentForm = useRef<typeof form | null>(null);
  const [newNumber, setNewNumber] = useState("");
  const [numberError, setNumberError] = useState("");
  const [emailError, setEmailError] = useState("");
  const [newAllowlistEmail, setNewAllowlistEmail] = useState("");
  const [allowlistError, setAllowlistError] = useState("");
  const [saving, setSaving] = useState(false);
  const [saveMessage, setSaveMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [websiteBriefOpen, setWebsiteBriefOpen] = useState(false);
  const [websiteRefreshing, setWebsiteRefreshing] = useState(false);
  const [websiteRefreshError, setWebsiteRefreshError] = useState("");
  const [avatarSyncBusy, setAvatarSyncBusy] = useState<"import" | "push" | null>(null);
  const [avatarSyncMessage, setAvatarSyncMessage] =
    useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [actionError, setActionError] = useState("");
  // Google Calendar picker: the account's writable calendars, loaded once the card is open and
  // the integration is connected. null = not loaded yet; [] after a failed load (see error).
  const [calendarOptions, setCalendarOptions] = useState<CalendarOption[] | null>(null);
  const [calendarLoadError, setCalendarLoadError] = useState(false);
  const [calendarSaving, setCalendarSaving] = useState(false);
  const [calendarSavedAt, setCalendarSavedAt] = useState<number | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState(false);
  const [tab, setTab] = useState<"general" | "catalog" | "integrations" | "automations" | "templates" | "danger">("general");
  const [smtpFormOpen, setSmtpFormOpen] = useState(false);
  const [smtpSaving, setSmtpSaving] = useState(false);
  const [smtpError, setSmtpError] = useState<string | null>(null);
  const [smtpForm, setSmtpForm] = useState({
    host: "",
    port: "587",
    username: "",
    password: "",
    fromAddress: "",
    security: "STARTTLS",
    imapEnabled: false,
    imapHost: "",
    imapPort: "993",
    imapSecurity: "SSL",
  });
  // Standalone IMAP-only form: adds inbox reading to an already-connected app-password (SMTP)
  // account. Never touches the SMTP password — only the three IMAP connection fields.
  const [imapFormOpen, setImapFormOpen] = useState(false);
  const [imapSaving, setImapSaving] = useState(false);
  const [imapError, setImapError] = useState<string | null>(null);
  const [imapForm, setImapForm] = useState({ imapHost: "", imapPort: "993", imapSecurity: "SSL" });
  // null = automations overview (catalog + suggestions); a key = full-page config view for that
  // automation only, with a back control.
  const [automationSubTab, setAutomationSubTab] = useState<
    | "reminders"
    | "referral"
    | "operatingHours"
    | "orderCutoff"
    | "batch"
    | "survey"
    | "scheduledAnnouncements"
    | "appointmentReminders"
    | "vacationMode"
    | "ownerAlerts"
    | "voiceCalls"
    | null
  >(null);
  const [wabaIdInput, setWabaIdInput] = useState("");
  const [wabaSaving, setWabaSaving] = useState(false);
  const [wabaSavedAt, setWabaSavedAt] = useState(false);
  const [wabaError, setWabaError] = useState("");
  const [templates, setTemplates] = useState<MessageTemplate[]>([]);
  const [templatesLoading, setTemplatesLoading] = useState(false);
  const [templatesError, setTemplatesError] = useState("");
  const [templateForm, setTemplateForm] = useState({
    name: "",
    language: "es_ES" as string,
    category: "MARKETING" as (typeof TEMPLATE_CATEGORIES)[number],
    bodyText: "",
    headerText: "",
    // "text" also covers "no header" (blank headerText); "image" makes the header an image banner.
    headerType: "text" as "text" | "image",
    headerImageFile: null as File | null,
    footerText: "",
    bodyExamples: "",
    quickReplyButtons: [] as TemplateButtonRow[],
    // AUTHENTICATION only: Meta writes the body, so these are the whole template.
    codeExpirationMinutes: "10",
    otpButtonText: "",
    securityRecommendation: true,
  });
  // Bumped on every form reset so the uncontrolled file input remounts empty.
  const [templateFormEpoch, setTemplateFormEpoch] = useState(0);
  const [templateCreating, setTemplateCreating] = useState(false);
  const [templateMessage, setTemplateMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  // When set, the form edits this existing template (PUT) instead of creating a new one (POST).
  const [editingTemplate, setEditingTemplate] = useState<MessageTemplate | null>(null);
  const [reminderForm, setReminderForm] = useState({
    enabled: false,
    timezone: "Europe/Madrid",
    instruction: "",
    templateName: "",
    templateLanguage: "es_ES",
    // Comma-separated in the UI; use {{name}} / {{feed}} sentinels. Split on save.
    templateParams: "",
    feedUrl: "",
    // Weekly menu filling {{feed}}: weekday → value. Date overrides win per date.
    weeklyValues: {} as Record<string, string>,
    dateOverrides: [] as { date: string; value: string; price: string }[],
    // Optional per-dish price (euros text) for the pay-first batch flow; blank = flat price.
    weeklyValuePrices: {} as Record<string, string>,
  });
  const [reminderSubscriberCount, setReminderSubscriberCount] = useState<number | null>(null);
  const [reminderSaving, setReminderSaving] = useState(false);
  const [reminderMessage, setReminderMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [batchForm, setBatchForm] = useState({ enabled: false, minRations: "10" });
  const [batchSaving, setBatchSaving] = useState(false);
  const [batchMessage, setBatchMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [hoursForm, setHoursForm] = useState<{
    enabled: boolean;
    timezone: string;
    days: Record<Weekday, DayForm>;
  }>({ enabled: false, timezone: "Europe/Madrid", days: defaultDays() });
  const [hoursSaving, setHoursSaving] = useState(false);
  const [hoursMessage, setHoursMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [batchStatus, setBatchStatus] = useState<{
    serviceDate: string;
    totalRations: number;
    pledgeCount: number;
    minRations: number;
    kitchenOpen: boolean;
    settled: boolean;
    decisionPending: boolean;
    // The already-settled day awaiting cook-or-cancel — NOT serviceDate (that's the next
    // accepting day once the cutoff passes). The decision endpoint needs this date.
    decisionDate: string | null;
  } | null>(null);
  const [batchDeciding, setBatchDeciding] = useState(false);
  const [batchDecisionMessage, setBatchDecisionMessage] = useState<
    { kind: "ok" | "err"; text: string } | null
  >(null);
  const [manualOrders, setManualOrders] = useState<
    { id: string; rations: number; note: string | null; serviceDate: string }[]
  >([]);
  const [manualForm, setManualForm] = useState({ rations: "1", note: "" });
  const [manualSaving, setManualSaving] = useState(false);
  const [manualMessage, setManualMessage] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [catalogProductCount, setCatalogProductCount] = useState(0);
  const [documents, setDocuments] = useState<BotAssetDocument[]>([]);
  const [documentUploading, setDocumentUploading] = useState(false);
  const [documentError, setDocumentError] = useState("");
  const documentInputRef = useRef<HTMLInputElement | null>(null);
  const [stripeStatus, setStripeStatus] = useState<StripeConnectStatus | null>(null);
  const { lang } = useLanguage();
  const t = translations[lang];
  const tpl = pick(templatesI18n, lang);
  // Capabilities are provisioned per bot by the platform — they decide which Automations a bot
  // exposes (e.g. only food/delivery bots see order cutoff + batch pre-order + offline orders, and
  // only bots running a referral programme see the Referral tab).
  const hasFoodOrdering = (bot?.capabilities ?? []).includes("FOOD_ORDERING");
  const hasReferral = (bot?.capabilities ?? []).includes("REFERRAL");
  const hasSurveys = (bot?.capabilities ?? []).includes("SURVEYS");
  const hasScheduledAnnouncements =
    (bot?.capabilities ?? []).includes("SCHEDULED_ANNOUNCEMENTS");
  const hasAppointments = (bot?.capabilities ?? []).includes("APPOINTMENTS");
  const hasIntegrationsApi = (bot?.capabilities ?? []).includes("INTEGRATIONS");
  const hasVoiceCalls = (bot?.capabilities ?? []).includes("VOICE_CALLS");

  const fetchBot = useCallback(async () => {
    const sent = sentForm.current;
    sentForm.current = null;
    setBotError(false);
    let res: Response;
    try {
      res = await fetch(`/api/bots/${id}`);
    } catch {
      setBotError(true);
      return;
    }
    if (!res.ok) {
      setBotError(true);
      return;
    }
    {
      const data = await res.json();
      setBot(data);
      const loaded = {
        name: data.name,
        personality: data.personality,
        avatarUrl: data.avatarUrl || "",
        avatarMascot: data.avatarMascot || "",
        avatarHair: data.avatarMascot ? data.avatarHair || "" : "",
        avatarHairColor: data.avatarMascot && data.avatarHair ? data.avatarHairColor || "" : "",
        avatarGlasses: data.avatarMascot ? data.avatarGlasses || "" : "",
        brandBackground: data.brandBackground || "",
        brandText: data.brandText || "",
        brandAccent: data.brandAccent || "",
        replyMode: data.replyMode || "ALL",
        whitelistNumbers: data.whitelistNumbers || [],
        dailyMessageLimit: data.dailyMessageLimit ?? null,
        language: data.language || "es",
        timezone: data.timezone || "Europe/Madrid",
        category: data.category || "GENERAL",
        notificationEmail: data.notificationEmail || "",
        emailAllowlist: data.emailAllowlist || [],
        businessWebsite: data.businessWebsite || "",
        businessDescription: data.businessDescription || "",
        businessStreet: data.businessStreet || "",
        businessCity: data.businessCity || "",
        businessPostalCode: data.businessPostalCode || "",
        businessPhone: data.businessPhone || "",
        businessInstagram: data.businessInstagram || "",
        businessMapsUrl: data.businessMapsUrl || "",
      };
      // After a save, only the fields still equal to what was sent take the server's value: the
      // owner may have typed in them while the save and the reload ran.
      setForm(
        sent
          ? (f) => {
              const unchanged = untouchedFields(f, sent);
              return { ...f, ...Object.fromEntries(Object.entries(loaded).filter(([key]) => key in unchanged)) };
            }
          : loaded,
      );
      loadedForm.current = loaded;
      setWabaIdInput(data.whatsappBusinessAccountId || "");
      setReminderForm({
        enabled: Boolean(data.dailyReminderEnabled),
        timezone: data.dailyReminderTimezone || "Europe/Madrid",
        instruction: data.dailyReminderInstruction || "",
        templateName: data.dailyReminderTemplateName || "",
        templateLanguage: data.dailyReminderTemplateLanguage || "es_ES",
        templateParams: Array.isArray(data.dailyReminderTemplateParams)
          ? data.dailyReminderTemplateParams.join(", ")
          : "",
        feedUrl: data.dailyReminderFeedUrl || "",
        weeklyValues: Array.isArray(data.dailyReminderWeeklyValues)
          ? Object.fromEntries(
              data.dailyReminderWeeklyValues.map(
                (m: { day: string; value: string }) => [m.day, m.value],
              ),
            )
          : {},
        weeklyValuePrices: Array.isArray(data.dailyReminderWeeklyValues)
          ? Object.fromEntries(
              data.dailyReminderWeeklyValues.map(
                (m: { day: string; priceMinor?: number | null }) => [
                  m.day,
                  m.priceMinor != null ? (m.priceMinor / 100).toFixed(2) : "",
                ],
              ),
            )
          : {},
        dateOverrides: Array.isArray(data.dailyReminderDateOverrides)
          ? data.dailyReminderDateOverrides.map(
              (o: { date: string; value: string; priceMinor?: number | null }) => ({
                date: o.date,
                value: o.value,
                price: o.priceMinor != null ? (o.priceMinor / 100).toFixed(2) : "",
              }),
            )
          : [],
      });
      setBatchForm({
        enabled: Boolean(data.batchPreorderEnabled),
        minRations: data.batchMinRations != null ? String(data.batchMinRations) : "10",
      });
      const savedHours = Array.isArray(data.operatingHours) ? data.operatingHours : [];
      const days = defaultDays();
      if (savedHours.length > 0) {
        // Start from all-closed and apply only the saved open days, so a day dropped from the
        // schedule shows as closed rather than keeping the template default.
        for (const d of WEEKDAYS) days[d] = { ...days[d], open: false };
        for (const entry of savedHours) {
          const key = entry.day as Weekday;
          if (WEEKDAYS.includes(key)) {
            days[key] = { open: true, from: entry.open, to: entry.close };
          }
        }
      }
      setHoursForm({
        enabled: Boolean(data.operatingHoursEnabled),
        timezone: data.operatingHoursTimezone || "Europe/Madrid",
        days,
      });
    }
    // Refresh the read-only automations catalog (eligibility + on/off state) alongside the bot.
    // Non-fatal: the rest of the settings page works without it.
    try {
      const catalogRes = await fetch(`/api/bots/${id}/automations`);
      if (catalogRes.ok) {
        const catalog = await catalogRes.json();
        if (Array.isArray(catalog)) setAutomationCatalog(catalog);
      }
    } catch {
      /* keep whatever catalog we had */
    }
  }, [id]);

  // While the platform is reading the website, re-poll status every 10s until it leaves
  // PENDING. Status-only: setBot alone, never setForm — fetchBot() would wipe any unsaved
  // edit the owner is mid-typing elsewhere on the tab. Cleared on unmount and as soon as the
  // status settles.
  useEffect(() => {
    if (bot?.websiteKnowledgeStatus !== "PENDING") return;
    const timer = setInterval(() => {
      void (async () => {
        try {
          const res = await fetch(`/api/bots/${id}`);
          if (res.ok) setBot(await res.json());
        } catch {
          // transient — the next tick retries
        }
      })();
    }, 10_000);
    return () => clearInterval(timer);
  }, [bot?.websiteKnowledgeStatus, id]);

  const handleWebsiteRefresh = async () => {
    setWebsiteRefreshing(true);
    setWebsiteRefreshError("");
    try {
      const res = await fetch(`/api/bots/${id}/business/website/refresh`, { method: "POST" });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setWebsiteRefreshError(data?.error || t.websiteKnowledgeFailed);
        return;
      }
      setBot(await res.json());
    } finally {
      setWebsiteRefreshing(false);
    }
  };

  const fetchReminderSubscribers = useCallback(async () => {
    try {
      const res = await fetch(`/api/bots/${id}/daily-reminder/subscribers`);
      if (res.ok) {
        const data = await res.json();
        if (typeof data?.count === "number") setReminderSubscriberCount(data.count);
      }
    } catch {
      // best-effort — UI shows "—" if unknown
    }
  }, [id]);

  useEffect(() => { fetchReminderSubscribers(); }, [fetchReminderSubscribers]);

  const fetchBatchStatus = useCallback(async () => {
    try {
      const res = await fetch(`/api/bots/${id}/batch-preorder/status`);
      if (res.ok) {
        setBatchStatus(await res.json());
      }
    } catch {
      // best-effort — the widget hides if unknown
    }
  }, [id]);

  useEffect(() => { fetchBatchStatus(); }, [fetchBatchStatus]);

  async function handleBatchDecision(cook: boolean) {
    if (!batchStatus?.decisionDate) return;
    const confirmText = cook ? t.batchDecisionCookConfirm : t.batchDecisionCancelConfirm;
    if (!window.confirm(confirmText)) return;
    setBatchDeciding(true);
    setBatchDecisionMessage(null);
    try {
      const res = await fetch(`/api/bots/${id}/batch-preorder/decision`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ serviceDate: batchStatus.decisionDate, cook }),
      });
      const data = await res.json();
      if (!res.ok) {
        setBatchDecisionMessage({ kind: "err", text: data?.error || t.batchDecisionError });
      } else {
        let text = cook ? t.batchDecisionDoneCook : t.batchDecisionDoneCancel;
        if (data?.refundsFailed > 0) {
          text += ` ⚠️ ${data.refundsFailed} ${t.batchDecisionRefundsFailed}`;
        }
        setBatchDecisionMessage({
          kind: data?.refundsFailed > 0 ? "err" : "ok",
          text,
        });
        fetchBatchStatus();
      }
    } catch {
      setBatchDecisionMessage({ kind: "err", text: t.batchDecisionError });
    } finally {
      setBatchDeciding(false);
    }
  }

  const fetchManualOrders = useCallback(async () => {
    try {
      const res = await fetch(`/api/bots/${id}/batch-preorder/manual-orders`);
      if (res.ok) {
        const data = await res.json();
        if (Array.isArray(data)) setManualOrders(data);
      }
    } catch {
      // best-effort
    }
  }, [id]);

  useEffect(() => { fetchManualOrders(); }, [fetchManualOrders]);

  async function handleAddManualOrder(e: React.FormEvent) {
    e.preventDefault();
    setManualMessage(null);
    setManualSaving(true);
    const res = await fetch(`/api/bots/${id}/batch-preorder/manual-orders`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        rations: manualForm.rations === "" ? null : Number(manualForm.rations),
        note: manualForm.note.trim() || null,
      }),
    });
    setManualSaving(false);
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      setManualMessage({ kind: "err", text: data?.error || t.manualOrderSaveError });
      return;
    }
    setManualForm({ rations: "1", note: "" });
    fetchManualOrders();
    fetchBatchStatus();
  }

  async function handleDeleteManualOrder(orderId: string) {
    const res = await fetch(`/api/bots/${id}/batch-preorder/manual-orders/${orderId}`, {
      method: "DELETE",
    });
    if (res.ok) {
      fetchManualOrders();
      fetchBatchStatus();
    } else {
      setActionError(t.actionFailed);
    }
  }

  async function handleSaveReminder(e: React.FormEvent) {
    e.preventDefault();
    setReminderMessage(null);
    setReminderSaving(true);
    const res = await fetch(`/api/bots/${id}/daily-reminder`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        enabled: reminderForm.enabled,
        timezone: reminderForm.timezone.trim(),
        instruction: reminderForm.instruction.trim(),
        templateName: reminderForm.templateName.trim() || null,
        templateLanguage: reminderForm.templateName.trim()
          ? reminderForm.templateLanguage
          : null,
        templateParams: reminderForm.templateParams
          .split(",")
          .map((p) => p.trim())
          .filter((p) => p.length > 0),
        feedUrl: reminderForm.feedUrl.trim() || null,
        weeklyValues: WEEKDAYS
          .filter((d) => (reminderForm.weeklyValues[d] || "").trim().length > 0)
          .map((d) => ({
            day: d,
            value: reminderForm.weeklyValues[d].trim(),
            priceMinor: eurosToMinor(reminderForm.weeklyValuePrices[d]),
          })),
        dateOverrides: reminderForm.dateOverrides
          .filter((o) => o.date && o.value.trim().length > 0)
          .map((o) => ({
            date: o.date,
            value: o.value.trim(),
            priceMinor: eurosToMinor(o.price),
          })),
      }),
    });
    setReminderSaving(false);
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      setReminderMessage({ kind: "err", text: data?.error || t.dailyReminderSaveError });
      return;
    }
    setReminderMessage({ kind: "ok", text: t.dailyReminderSaved });
    fetchBot();
    fetchReminderSubscribers();
  }


  async function handleSaveBatch(e: React.FormEvent) {
    e.preventDefault();
    setBatchMessage(null);
    setBatchSaving(true);
    const res = await fetch(`/api/bots/${id}/batch-preorder`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        enabled: batchForm.enabled,
        minRations: batchForm.minRations === "" ? null : Number(batchForm.minRations),
      }),
    });
    setBatchSaving(false);
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      setBatchMessage({ kind: "err", text: data?.error || t.batchPreorderSaveError });
      return;
    }
    setBatchMessage({ kind: "ok", text: t.batchPreorderSaved });
    fetchBot();
    fetchBatchStatus();
  }

  async function handleSaveHours(e: React.FormEvent) {
    e.preventDefault();
    setHoursMessage(null);
    const days = WEEKDAYS.filter((d) => hoursForm.days[d].open).map((d) => ({
      day: d,
      open: hoursForm.days[d].from,
      close: hoursForm.days[d].to,
    }));
    if (hoursForm.enabled && days.length === 0) {
      setHoursMessage({ kind: "err", text: t.operatingHoursNeedDay });
      return;
    }
    setHoursSaving(true);
    const res = await fetch(`/api/bots/${id}/operating-hours`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        enabled: hoursForm.enabled,
        timezone: hoursForm.timezone.trim(),
        days,
      }),
    });
    setHoursSaving(false);
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      setHoursMessage({ kind: "err", text: data?.error || t.operatingHoursSaveError });
      return;
    }
    setHoursMessage({ kind: "ok", text: t.operatingHoursSaved });
    fetchBot();
  }

  useEffect(() => { fetchBot(); }, [fetchBot]);

  const fetchDocuments = useCallback(async () => {
    try {
      const res = await fetch(`/api/bots/${id}/assets/documents`);
      if (res.ok) {
        const data = await res.json();
        if (Array.isArray(data)) setDocuments(data);
      }
    } catch {
      // backend may not be configured yet — silent
    }
  }, [id]);

  useEffect(() => { fetchDocuments(); }, [fetchDocuments]);

  const fetchStripeStatus = useCallback(async () => {
    try {
      const res = await fetch(`/api/stripe/connect/status`);
      if (res.ok) setStripeStatus(await res.json());
    } catch {
      // backend may not be configured yet — silent
    }
  }, []);

  useEffect(() => { fetchStripeStatus(); }, [fetchStripeStatus]);

  async function handleDocumentUpload(file: File) {
    setDocumentError("");
    if (file.size > DOCUMENT_MAX_BYTES) {
      setDocumentError(t.documentSizeError);
      return;
    }
    // Some browsers report empty contentType for .md/.txt; the backend rechecks anyway,
    // but we short-circuit on obviously-wrong types like image/* or video/*.
    if (file.type && !DOCUMENT_MIME_TYPES.includes(file.type)) {
      const ext = file.name.toLowerCase();
      const looksTextual = ext.endsWith(".txt") || ext.endsWith(".md") || ext.endsWith(".csv") || ext.endsWith(".pdf");
      if (!looksTextual) {
        setDocumentError(t.documentTypeError);
        return;
      }
    }
    setDocumentUploading(true);
    try {
      const form = new FormData();
      form.append("file", file, file.name);
      const res = await fetch(`/api/bots/${id}/assets/documents`, {
        method: "POST",
        body: form,
      });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setDocumentError(data?.error || t.documentUploadError);
      } else {
        await fetchDocuments();
      }
    } catch {
      setDocumentError(t.documentUploadError);
    } finally {
      setDocumentUploading(false);
      if (documentInputRef.current) documentInputRef.current.value = "";
    }
  }

  async function handleDocumentDelete(assetId: string) {
    setDocumentError("");
    const res = await fetch(`/api/bots/${id}/assets/documents/${assetId}`, { method: "DELETE" });
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      setDocumentError(data?.error || t.documentDeleteError);
      return;
    }
    setDocuments(documents.filter((d) => d.id !== assetId));
  }

  function handleAddNumber() {
    const trimmed = newNumber.trim();
    if (!E164_REGEX.test(trimmed)) {
      setNumberError(t.numberFormatError);
      return;
    }
    if (form.whitelistNumbers.includes(trimmed)) {
      setNumberError(t.numberExists);
      return;
    }
    setForm({ ...form, whitelistNumbers: [...form.whitelistNumbers, trimmed] });
    setNewNumber("");
    setNumberError("");
  }

  function handleRemoveNumber(number: string) {
    setForm({ ...form, whitelistNumbers: form.whitelistNumbers.filter((n) => n !== number) });
  }

  function handleAddAllowlistEmail() {
    const trimmed = newAllowlistEmail.trim().toLowerCase();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmed)) {
      setAllowlistError(t.notificationEmailError);
      return;
    }
    if (form.emailAllowlist.includes(trimmed)) {
      setAllowlistError(t.emailExists);
      return;
    }
    setForm({ ...form, emailAllowlist: [...form.emailAllowlist, trimmed] });
    setNewAllowlistEmail("");
    setAllowlistError("");
  }

  function handleRemoveAllowlistEmail(email: string) {
    setForm({ ...form, emailAllowlist: form.emailAllowlist.filter((e) => e !== email) });
  }

  // A pet whose JPEG render is still being drawn (AvatarField clears avatarUrl on every look change
  // and fills it a moment later). Saving then would send the pet without its render, which the
  // backend refuses, so Save waits for it.
  const petRenderOwed = !!form.avatarMascot && !form.avatarUrl;

  async function handleSave(e: React.FormEvent) {
    e.preventDefault();
    if (petRenderOwed) return;
    const emailTrimmed = form.notificationEmail.trim();
    if (emailTrimmed && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(emailTrimmed)) {
      setEmailError(t.notificationEmailError);
      return;
    }
    setEmailError("");
    setSaving(true);
    setSaveMessage(null);
    const sent = form;
    const untouched = untouchedFields(sent, loadedForm.current);
    try {
      const res = await fetch(`/api/bots/${id}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        // The pet's fields only when a pet is chosen: the proxy's enums refuse "", and avatarUrl alone
        // (a photo, or removal) is what clears the whole look on the backend. A pet sent without an
        // accessory removes it, so the look always goes as a whole.
        body: JSON.stringify({
          ...form,
          avatarMascot: form.avatarMascot || undefined,
          avatarHair: form.avatarMascot && form.avatarHair ? form.avatarHair : undefined,
          avatarHairColor: form.avatarMascot && form.avatarHair ? form.avatarHairColor || undefined : undefined,
          avatarGlasses: form.avatarMascot && form.avatarGlasses ? form.avatarGlasses : undefined,
          notificationEmail: emailTrimmed,
          ...untouched,
        }),
      });
      if (!res.ok) throw new Error();
      // Saved: these are now the values to compare with, even if the reload below fails.
      loadedForm.current = sent;
      setSaveMessage({ kind: "ok", text: t.savedOk });
      sentForm.current = sent;
      // Before Save is enabled again, so two reloads never overlap. Saved either way.
      await fetchBot().catch(() => {});
    } catch {
      setSaveMessage({ kind: "err", text: t.saveFailed });
    } finally {
      setSaving(false);
    }
  }

  async function handleImportWhatsappAvatar() {
    setAvatarSyncBusy("import");
    setAvatarSyncMessage(null);
    try {
      const res = await fetch(`/api/bots/${id}/avatar/import-whatsapp`, { method: "POST" });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data?.error);
      // The backend already persisted the imported avatar; mirror it into the form so the
      // preview updates and a later "Save" doesn't overwrite it with the stale value.
      const imported = {
        avatarUrl: data?.avatarUrl || "",
        avatarMascot: "",
        avatarHair: "",
        avatarHairColor: "",
        avatarGlasses: "",
      };
      setForm((f) => ({ ...f, ...imported }));
      if (loadedForm.current) loadedForm.current = { ...loadedForm.current, ...imported };
      setAvatarSyncMessage({ kind: "ok", text: t.avatarImportOk });
      fetchBot();
    } catch (err) {
      setAvatarSyncMessage({
        kind: "err",
        text: err instanceof Error && err.message ? err.message : t.avatarSyncFailed,
      });
    } finally {
      setAvatarSyncBusy(null);
    }
  }

  async function handlePushWhatsappAvatar() {
    setAvatarSyncBusy("push");
    setAvatarSyncMessage(null);
    try {
      const res = await fetch(`/api/bots/${id}/avatar/push-whatsapp`, { method: "POST" });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        throw new Error(data?.error);
      }
      setAvatarSyncMessage({ kind: "ok", text: t.avatarPushOk });
    } catch (err) {
      setAvatarSyncMessage({
        kind: "err",
        text: err instanceof Error && err.message ? err.message : t.avatarSyncFailed,
      });
    } finally {
      setAvatarSyncBusy(null);
    }
  }

  const fetchTemplates = useCallback(async () => {
    setTemplatesLoading(true);
    setTemplatesError("");
    try {
      const res = await fetch(`/api/bots/${id}/templates`);
      if (res.ok) {
        const data = await res.json();
        setTemplates(Array.isArray(data) ? data : []);
      } else {
        const data = await res.json().catch(() => ({}));
        setTemplatesError(data.error || tpl.loadError);
      }
    } catch {
      setTemplatesError(tpl.loadError);
    } finally {
      setTemplatesLoading(false);
    }
  }, [id, tpl.loadError]);

  useEffect(() => {
    if (tab === "templates" && bot?.whatsappBusinessAccountId) {
      fetchTemplates();
    }
  }, [tab, bot?.whatsappBusinessAccountId, fetchTemplates]);

  async function handleSaveWaba() {
    setWabaSaving(true);
    setWabaSavedAt(false);
    setWabaError("");
    try {
      const res = await fetch(`/api/bots/${id}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ whatsappBusinessAccountId: wabaIdInput.trim() }),
      });
      if (!res.ok) throw new Error();
      setWabaSavedAt(true);
      await fetchBot();
    } catch {
      setWabaError(t.saveFailed);
    } finally {
      setWabaSaving(false);
    }
  }

  // Local preview of the header image picked in the composer (object URL, revoked on change).
  const headerImagePreview = useMemo(
    () =>
      templateForm.headerImageFile
        ? URL.createObjectURL(templateForm.headerImageFile)
        : null,
    [templateForm.headerImageFile],
  );
  useEffect(() => {
    return () => {
      if (headerImagePreview) URL.revokeObjectURL(headerImagePreview);
    };
  }, [headerImagePreview]);

  // Prefills the form from an existing template so it can be edited in place. Name and language are
  // immutable on Meta, so they're shown read-only; everything else is editable.
  function startEditTemplate(tm: MessageTemplate) {
    setEditingTemplate(tm);
    setTemplateMessage(null);
    setTemplateForm({
      name: tm.name,
      language: (tm.language as string) || "es_ES",
      category: (TEMPLATE_CATEGORIES as readonly string[]).includes(tm.category || "")
        ? (tm.category as (typeof TEMPLATE_CATEGORIES)[number])
        : "MARKETING",
      bodyText: tm.bodyText || "",
      headerText: tm.headerText || "",
      headerType: tm.headerFormat === "IMAGE" ? "image" : "text",
      headerImageFile: null,
      footerText: tm.footerText || "",
      bodyExamples: (tm.bodyExamples || []).join(", "),
      quickReplyButtons: (tm.quickReplyButtons || []).map((label, i) => ({
        label,
        action: tm.buttonActions?.[i]?.type || "AI",
        param: tm.buttonActions?.[i]?.param ?? null,
      })),
      codeExpirationMinutes: "10",
      otpButtonText: "",
      securityRecommendation: true,
    });
    setTemplateFormEpoch((n) => n + 1);
    if (typeof window !== "undefined") window.scrollTo({ top: 0, behavior: "smooth" });
  }

  function cancelEditTemplate() {
    setEditingTemplate(null);
    setTemplateMessage(null);
    setTemplateForm((f) => ({
      ...f,
      name: "",
      bodyText: "",
      headerText: "",
      headerType: "text",
      headerImageFile: null,
      footerText: "",
      bodyExamples: "",
      quickReplyButtons: [],
    }));
    setTemplateFormEpoch((n) => n + 1);
  }

  // Quick-reply button editor (max 3, each label ≤25 chars). Action-first: a row's action determines
  // its behaviour and seeds a default label, but every label stays freely editable in the UI.
  function addTemplateButton(action: string = "AI") {
    setTemplateForm((f) => {
      if (f.quickReplyButtons.length >= TEMPLATE_BUTTON_MAX) return f;
      // Unsubscribe / Ask-quantity are unique per template; Pledge and AI can repeat.
      if ((action === "OPT_OUT" || action === "ASK_QUANTITY")
          && f.quickReplyButtons.some((b) => b.action === action)) {
        return f;
      }
      const param = action === "PLEDGE" ? 1 : null;
      const row: TemplateButtonRow = {
        label: derivedButtonLabel(action, param, f.language) ?? "",
        action,
        param,
      };
      return { ...f, quickReplyButtons: [...f.quickReplyButtons, row] };
    });
  }
  function patchTemplateButton(i: number, patch: Partial<TemplateButtonRow>) {
    setTemplateForm((f) => {
      const next = [...f.quickReplyButtons];
      const prev = next[i];
      const row = { ...prev, ...patch };
      if (patch.action !== undefined) {
        row.param = patch.action === "PLEDGE" ? (row.param ?? 1) : null;
        // Switching action seeds a sensible default label; the operator can still edit it.
        const seeded = derivedButtonLabel(row.action, row.param, f.language);
        if (seeded !== null) row.label = seeded;
      } else if (patch.param !== undefined && prev.action === "PLEDGE") {
        // Keep the pledge label in sync with the quantity, but only while it's untouched —
        // a custom label the operator typed is preserved.
        if (prev.label === pledgeButtonLabel(f.language, prev.param ?? 1)) {
          row.label = pledgeButtonLabel(f.language, row.param ?? 1);
        }
      }
      next[i] = row;
      return { ...f, quickReplyButtons: next };
    });
  }
  function removeTemplateButton(i: number) {
    setTemplateForm((f) => ({
      ...f,
      quickReplyButtons: f.quickReplyButtons.filter((_, idx) => idx !== i),
    }));
  }
  // Language change updates the default labels to the new language, but only for labels still at
  // their default — labels the operator customised are kept as-is.
  function changeTemplateLanguage(language: string) {
    setTemplateForm((f) => ({
      ...f,
      language,
      quickReplyButtons: f.quickReplyButtons.map((b) => {
        const oldDefault = derivedButtonLabel(b.action, b.param, f.language);
        const newDefault = derivedButtonLabel(b.action, b.param, language);
        return newDefault !== null && b.label === oldDefault ? { ...b, label: newDefault } : b;
      }),
    }));
  }

  async function handleCreateTemplate(e: React.FormEvent) {
    e.preventDefault();
    setTemplateMessage(null);
    const name = templateForm.name.trim();
    if (!editingTemplate && !TEMPLATE_NAME_REGEX.test(name)) {
      setTemplateMessage({ kind: "err", text: tpl.nameInvalid });
      return;
    }
    if (!editingTemplate && templateForm.category === "AUTHENTICATION") {
      const minutes = Number(templateForm.codeExpirationMinutes);
      if (!Number.isInteger(minutes) || minutes < 1 || minutes > 90) {
        setTemplateMessage({ kind: "err", text: tpl.authExpiry });
        return;
      }
      setTemplateCreating(true);
      const res = await fetch(`/api/bots/${id}/templates`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name,
          language: templateForm.language,
          category: "AUTHENTICATION",
          codeExpirationMinutes: minutes,
          otpButtonText: templateForm.otpButtonText.trim() || null,
          addSecurityRecommendation: templateForm.securityRecommendation,
        }),
      });
      setTemplateCreating(false);
      if (res.ok) {
        setTemplateMessage({ kind: "ok", text: tpl.created });
        setTemplateForm((f) => ({ ...f, name: "", otpButtonText: "" }));
        fetchTemplates();
      } else {
        const data = await res.json().catch(() => ({}));
        setTemplateMessage({ kind: "err", text: data.error || tpl.loadError });
      }
      return;
    }
    const wantsImageHeader = templateForm.headerType === "image";
    const keepsExistingImage =
      wantsImageHeader &&
      !templateForm.headerImageFile &&
      !!editingTemplate?.hasHeaderImage;
    if (wantsImageHeader && !templateForm.headerImageFile && !keepsExistingImage) {
      setTemplateMessage({ kind: "err", text: tpl.headerImageRequired });
      return;
    }
    setTemplateCreating(true);

    // Image headers: stage the file first; the create/edit request references the returned key.
    let headerImageKey: string | null = null;
    if (wantsImageHeader && templateForm.headerImageFile) {
      const upload = new FormData();
      upload.append("file", templateForm.headerImageFile);
      const uploadRes = await fetch(`/api/bots/${id}/templates/header-image`, {
        method: "POST",
        body: upload,
      });
      if (!uploadRes.ok) {
        const data = await uploadRes.json().catch(() => ({}));
        setTemplateCreating(false);
        setTemplateMessage({ kind: "err", text: data.error || tpl.headerImageUploadError });
        return;
      }
      headerImageKey = (await uploadRes.json()).key || null;
    }

    const bodyExamples = templateForm.bodyExamples
      .split(",")
      .map((v) => v.trim())
      .filter((v) => v.length > 0);
    const rows = templateForm.quickReplyButtons.filter((b) => b.label.trim().length > 0);
    const quickReplyButtons = rows.map((b) => b.label.trim());
    const buttonActions = rows.map((b) => ({
      type: b.action,
      param: b.action === "PLEDGE" ? (b.param ?? 1) : null,
    }));
    const headerText = wantsImageHeader ? null : templateForm.headerText || null;

    let res: Response;
    if (editingTemplate) {
      // Edit: name/language are immutable; templateName is sent so the server can key the bindings.
      res = await fetch(`/api/bots/${id}/templates/${encodeURIComponent(editingTemplate.id || "")}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          templateName: editingTemplate.name,
          category: templateForm.category,
          bodyText: templateForm.bodyText,
          headerText,
          footerText: templateForm.footerText || null,
          bodyExamples,
          quickReplyButtons,
          buttonActions,
          headerImageKey,
          keepHeaderImage: keepsExistingImage,
        }),
      });
    } else {
      res = await fetch(`/api/bots/${id}/templates`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name,
          language: templateForm.language,
          category: templateForm.category,
          bodyText: templateForm.bodyText,
          headerText,
          footerText: templateForm.footerText || null,
          bodyExamples,
          quickReplyButtons,
          buttonActions,
          headerImageKey,
        }),
      });
    }
    setTemplateCreating(false);
    if (res.ok) {
      setTemplateMessage({ kind: "ok", text: editingTemplate ? tpl.edited : tpl.created });
      setEditingTemplate(null);
      setTemplateForm((f) => ({
        ...f,
        name: "",
        bodyText: "",
        headerText: "",
        headerType: "text",
        headerImageFile: null,
        footerText: "",
        bodyExamples: "",
        quickReplyButtons: [],
      }));
      setTemplateFormEpoch((n) => n + 1);
      fetchTemplates();
    } else {
      const data = await res.json().catch(() => ({}));
      setTemplateMessage({ kind: "err", text: data.error || tpl.loadError });
    }
  }

  async function handleDeleteTemplate(name: string) {
    if (!confirm(`${tpl.deleteConfirm} "${name}"?`)) return;
    const res = await fetch(`/api/bots/${id}/templates?name=${encodeURIComponent(name)}`, {
      method: "DELETE",
    });
    if (res.ok) {
      fetchTemplates();
    } else {
      const data = await res.json().catch(() => ({}));
      setTemplatesError(data.error || tpl.loadError);
    }
  }

  // One consent connects Calendar and Gmail sending, whichever card the owner pressed.
  const googleConnect = useGoogleConnect(id, "SETTINGS");
  // A provider this instance has no credentials for is shown off, with the reason. Unknown
  // (loading or unreadable) counts as on: only an explicit false disables.
  const features = useInstanceFeatures();
  const googleOff = features?.google === false;
  const stripeOff = features?.stripeConnect === false;
  const googleReturn = useGoogleReturnFlag();
  useEffect(() => {
    if (googleReturn || new URLSearchParams(window.location.search).get("tab") === "integrations") {
      setTab("integrations");
    }
  }, [googleReturn]);

  async function disconnectIntegration(type: string) {
    await fetch(`/api/bots/${id}/integrations`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ type, enabled: false }),
    }).then(
      (res) => {
        if (!res.ok) setActionError(t.actionFailed);
      },
      () => setActionError(t.actionFailed),
    );
    fetchBot();
  }

  const calendarConnected =
    bot?.integrations.find((i) => i.type === "GOOGLE_CALENDAR")?.enabled ?? false;

  const fetchCalendarOptions = useCallback(async () => {
    setCalendarLoadError(false);
    try {
      const res = await fetch(`/api/bots/${id}/integrations/google-calendar/calendars`);
      if (!res.ok) throw new Error(String(res.status));
      const data = await res.json();
      setCalendarOptions(Array.isArray(data) ? data : []);
    } catch {
      setCalendarOptions([]);
      setCalendarLoadError(true);
    }
  }, [id]);

  // Load the list only while the card is visible and the account is connected; a disconnect
  // drops it so a later reconnect (possibly another account) fetches fresh.
  useEffect(() => {
    if (tab !== "integrations" || !calendarConnected) {
      setCalendarOptions(null);
      return;
    }
    fetchCalendarOptions();
  }, [tab, calendarConnected, fetchCalendarOptions]);

  // "Calendar saved" gives way to the help line again after a moment.
  useEffect(() => {
    if (calendarSavedAt === null) return;
    const timer = setTimeout(() => setCalendarSavedAt(null), 3000);
    return () => clearTimeout(timer);
  }, [calendarSavedAt]);

  async function chooseCalendar(calendarId: string) {
    setCalendarSaving(true);
    setCalendarSavedAt(null);
    try {
      const res = await fetch(`/api/bots/${id}/integrations/google-calendar/calendar`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ calendarId }),
      });
      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setActionError(data.error || t.actionFailed);
        return;
      }
      setCalendarSavedAt(Date.now());
      fetchBot();
    } catch {
      setActionError(t.actionFailed);
    } finally {
      setCalendarSaving(false);
    }
  }

  function applySmtpPreset(key: keyof typeof SMTP_PRESETS) {
    const preset = SMTP_PRESETS[key];
    setSmtpForm((f) => ({
      ...f,
      host: preset.host,
      port: preset.port,
      security: preset.security,
      imapHost: preset.imapHost,
      imapPort: preset.imapPort,
      imapSecurity: preset.imapSecurity,
    }));
  }

  // Gmail-only → "Enable inbox reading": opens the same app-password form used for a fresh
  // connect, pre-filled with the Gmail host/port/security and the IMAP toggle already on — the
  // owner only has to paste the app password.
  function openSmtpFormForGmailUpgrade() {
    const preset = SMTP_PRESETS.gmail;
    setSmtpForm((f) => ({
      ...f,
      host: preset.host,
      port: preset.port,
      security: preset.security,
      imapHost: preset.imapHost,
      imapPort: preset.imapPort,
      imapSecurity: preset.imapSecurity,
      imapEnabled: true,
    }));
    setSmtpError(null);
    setSmtpFormOpen(true);
  }

  // Preset chips inside the standalone IMAP-only form: fill only the three IMAP fields, never
  // the SMTP (send) side, since that account is already connected.
  function applyImapPreset(key: keyof typeof SMTP_PRESETS) {
    const preset = SMTP_PRESETS[key];
    setImapForm({ imapHost: preset.imapHost, imapPort: preset.imapPort, imapSecurity: preset.imapSecurity });
  }

  // SMTP already connected, inbox reading currently off → add the IMAP leg without ever asking
  // for the password again.
  async function submitImap(e: React.FormEvent) {
    e.preventDefault();
    setImapSaving(true);
    setImapError(null);
    const res = await fetch(`/api/bots/${id}/integrations/smtp/imap`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        imapHost: imapForm.imapHost,
        imapPort: Number(imapForm.imapPort),
        imapSecurity: imapForm.imapSecurity,
      }),
    });
    setImapSaving(false);
    if (res.ok) {
      setImapFormOpen(false);
      setImapForm({ imapHost: "", imapPort: "993", imapSecurity: "SSL" });
      fetchBot();
    } else {
      const data = await res.json().catch(() => ({}));
      setImapError(data.error || t.smtpConnectError);
    }
  }

  // SMTP connected, inbox reading on → turn it off. Sending keeps working; only the IMAP leg goes.
  async function disableImapReading() {
    setImapError(null);
    const res = await fetch(`/api/bots/${id}/integrations/smtp/imap`, { method: "DELETE" });
    if (res.ok) {
      fetchBot();
    } else {
      const data = await res.json().catch(() => ({}));
      setActionError(data.error || t.actionFailed);
    }
  }

  async function submitSmtp(e: React.FormEvent) {
    e.preventDefault();
    setSmtpSaving(true);
    setSmtpError(null);
    // The three IMAP fields must be sent together or not at all — when inbox reading is off they
    // are absent from the body entirely (not empty strings), per the backend's all-or-nothing check.
    const { imapEnabled, imapHost, imapPort, imapSecurity, ...smtpFields } = smtpForm;
    const body: Record<string, unknown> = { ...smtpFields, port: Number(smtpFields.port) };
    if (imapEnabled) {
      body.imapHost = imapHost;
      body.imapPort = Number(imapPort);
      body.imapSecurity = imapSecurity;
    }
    const res = await fetch(`/api/bots/${id}/integrations/smtp`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
    setSmtpSaving(false);
    if (res.ok) {
      setSmtpFormOpen(false);
      setSmtpForm({
        host: "", port: "587", username: "", password: "", fromAddress: "", security: "STARTTLS",
        imapEnabled: false, imapHost: "", imapPort: "993", imapSecurity: "SSL",
      });
      fetchBot();
    } else {
      const data = await res.json().catch(() => ({}));
      setSmtpError(data.error || t.smtpConnectError);
    }
  }

  async function disconnectStripe() {
    if (!confirm(t.disconnectStripeConfirm)) return;
    try {
      const res = await fetch(`/api/stripe/connect/disconnect`, { method: "POST" });
      if (!res.ok) throw new Error();
    } catch {
      setActionError(t.actionFailed);
    }
    fetchStripeStatus();
  }

  async function handleDelete() {
    if (!confirm(t.confirmDelete)) return;
    setDeleting(true);
    setDeleteError(false);
    try {
      const res = await fetch(`/api/bots/${id}`, { method: "DELETE" });
      if (!res.ok) throw new Error();
      router.push("/bots");
    } catch {
      setDeleteError(true);
      setDeleting(false);
    }
  }

  if (botError && !bot) {
    return (
      <div className="max-w-xl bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6">
        <p className="text-sm text-zinc-700 dark:text-zinc-200">{t.settingsLoadError}</p>
        <button
          type="button"
          onClick={fetchBot}
          className="mt-3 bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950"
        >
          {t.retry}
        </button>
      </div>
    );
  }
  if (!bot) {
    return (
      <div className="max-w-xl" aria-hidden="true">
        <div className="h-8 w-48 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none mb-4" />
        <div className="flex gap-4 border-b border-zinc-200 dark:border-zinc-700 mb-6 pb-2">
          {[0, 1, 2, 3].map((i) => (
            <div key={i} className="h-5 w-20 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
          ))}
        </div>
        <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5">
          {[0, 1, 2].map((i) => (
            <div key={i} className="space-y-2">
              <div className="h-3.5 w-28 rounded bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
              <div className="h-9 w-full rounded-lg bg-zinc-100 dark:bg-zinc-800 animate-pulse motion-reduce:animate-none" />
            </div>
          ))}
        </div>
      </div>
    );
  }

  const tabs: { key: typeof tab; label: string; danger?: boolean }[] = [
    { key: "general", label: t.tabGeneral },
    { key: "catalog", label: t.tabCatalog },
    { key: "integrations", label: t.tabIntegrations },
    { key: "automations", label: t.tabAutomations },
    { key: "templates", label: tpl.tab },
    { key: "danger", label: t.tabDanger, danger: true },
  ];

  return (
    <div className="max-w-xl">
      <h1 className="text-2xl font-bold mb-4">{t.botSettings}</h1>

      <nav className="flex border-b border-zinc-200 dark:border-zinc-700 mb-6 -mx-1 overflow-x-auto" aria-label="Settings sections">
        {tabs.map(({ key, label, danger }) => {
          const active = tab === key;
          const baseColor = danger ? "text-red-600 dark:text-red-400" : "text-zinc-700 dark:text-zinc-200";
          return (
            <button
              key={key}
              type="button"
              onClick={() => setTab(key)}
              className={`shrink-0 px-4 py-2 text-sm font-medium border-b-2 transition-colors ${
                active
                  ? `border-[#25D366] ${danger ? "text-red-600 dark:text-red-400" : "text-zinc-900 dark:text-zinc-100"}`
                  : `border-transparent ${baseColor} hover:text-zinc-900 dark:hover:text-white`
              }`}
            >
              {label}
            </button>
          );
        })}
      </nav>

      {googleReturn && (
        <p
          role="status"
          className="mb-4 rounded-xl border border-zinc-200 dark:border-zinc-700 bg-zinc-50 dark:bg-zinc-800/50 px-4 py-3 text-sm text-zinc-800 dark:text-zinc-100"
        >
          {googleReturnNotice(t, googleReturn, {
            calendar: bot.integrations.some((i) => i.type === "GOOGLE_CALENDAR" && i.enabled),
            gmail: bot.integrations.some((i) => i.type === "GMAIL" && i.enabled),
            mailbox: bot.integrations.some((i) => i.type === "SMTP" && i.enabled),
          })}
        </p>
      )}

      {actionError && (
        <div className="mb-4 flex items-start justify-between gap-3 rounded-xl border border-red-200 dark:border-red-800 bg-red-50 dark:bg-red-900/30 px-4 py-3">
          <p className="text-sm text-red-700 dark:text-red-300">{actionError}</p>
          <button
            type="button"
            onClick={() => setActionError("")}
            aria-label={t.cancel}
            className="shrink-0 text-red-400 hover:text-red-600 dark:hover:text-red-300 rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-600"
          >
            ✕
          </button>
        </div>
      )}

      {tab === "general" && (
      <form onSubmit={handleSave} className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6">
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.botName}</label>
          <input
            type="text"
            required
            value={form.name}
            onChange={(e) => setForm({ ...form, name: e.target.value })}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
        </div>
        {/* HR flavor: the system prompt is platform-fixed (backend drops personality patches) */}
        {!IS_HR && (
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.personalityPrompt}</label>
          <textarea
            required
            rows={5}
            value={form.personality}
            onChange={(e) => setForm({ ...form, personality: e.target.value })}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors resize-none dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
          <InstructionVersions
            botId={id}
            current={bot?.personality ?? ""}
            onRestored={(personality) => {
              setForm((f) => ({ ...f, personality }));
              if (loadedForm.current) loadedForm.current = { ...loadedForm.current, personality };
              setBot((b) => (b ? { ...b, personality } : b));
            }}
          />
        </div>
        )}
        <AvatarField
          botName={form.name}
          label={t.avatarUrlLabel}
          value={{
            avatarUrl: form.avatarUrl,
            avatarMascot: form.avatarMascot,
            avatarHair: form.avatarHair,
            avatarHairColor: form.avatarHairColor,
            avatarGlasses: form.avatarGlasses,
          }}
          onChange={(avatar) => setForm((f) => ({ ...f, ...avatar }))}
        />
        {/* Brand colours for Instagram Lab creatives. Three knobs; the artboards derive the
            rest by luminance. Saved with the rest of the form (all three ride the same PUT). */}
        <div className="mt-2">
          <label className="block text-sm font-medium mb-1 dark:text-zinc-200">
            {t.brandColorsTitle}
          </label>
          <p className="text-sm text-zinc-500 dark:text-zinc-400 mb-2">{t.brandColorsHint}</p>
          <div className="flex flex-wrap items-end gap-4">
            {([
              ["brandBackground", t.brandBackgroundLabel],
              ["brandText", t.brandTextLabel],
              ["brandAccent", t.brandAccentLabel],
            ] as const).map(([key, label]) => (
              <div key={key}>
                <label htmlFor={`brand-${key}`} className="block text-xs text-zinc-500 dark:text-zinc-400 mb-1">
                  {label}
                </label>
                <input
                  id={`brand-${key}`}
                  type="color"
                  value={form[key] || (key === "brandBackground" ? "#ffffff" : key === "brandText" ? "#18181b" : "#25D366")}
                  onChange={(e) => {
                    const value = e.target.value;
                    setForm((f) => {
                      const next = { ...f, [key]: value };
                      // Picking any colour completes the trio with sensible defaults, so a
                      // half-configured palette can never be submitted.
                      if (!next.brandBackground) next.brandBackground = "#ffffff";
                      if (!next.brandText) next.brandText = "#18181b";
                      if (!next.brandAccent) next.brandAccent = "#25d366";
                      return next;
                    });
                  }}
                  className="h-10 w-16 cursor-pointer rounded-lg border border-zinc-200 dark:border-zinc-700 bg-white dark:bg-zinc-900 p-1"
                />
              </div>
            ))}
            {form.brandBackground && (
              <div
                className="flex items-center gap-2 rounded-lg border border-zinc-200 dark:border-zinc-700 px-3 py-2 text-sm"
                style={{ background: form.brandBackground, color: form.brandText }}
              >
                <span>{form.name || "Aa"}</span>
                <span
                  className="rounded px-2 py-0.5 text-xs font-semibold"
                  style={{ background: form.brandAccent, color: form.brandBackground }}
                >
                  {"€"}
                </span>
              </div>
            )}
            {form.brandBackground && (
              <button
                type="button"
                onClick={() => setForm((f) => ({ ...f, brandBackground: "", brandText: "", brandAccent: "" }))}
                className="text-sm font-medium text-zinc-500 dark:text-zinc-400 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] rounded"
              >
                {t.brandColorsClear}
              </button>
            )}
          </div>
          {form.brandBackground && form.brandText
            && contrastRatioHex(form.brandText, form.brandBackground) < 4.5 && (
            <p className="mt-2 text-sm text-amber-800 dark:text-amber-300 bg-amber-50 dark:bg-amber-900/20 rounded-md px-3 py-2">
              {t.brandContrastWarning}
            </p>
          )}
        </div>

        {bot?.status === "CONNECTED" && (
          <div className="-mt-2">
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
              <button
                type="button"
                onClick={handleImportWhatsappAvatar}
                disabled={avatarSyncBusy !== null}
                className="text-sm font-medium text-green-700 dark:text-[#25D366] hover:underline disabled:opacity-50 disabled:no-underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] rounded"
              >
                {avatarSyncBusy === "import" ? t.avatarSyncWorking : t.avatarImportFromWhatsapp}
              </button>
              {!bot?.coexistence && (
                <button
                  type="button"
                  onClick={handlePushWhatsappAvatar}
                  disabled={avatarSyncBusy !== null || !bot?.avatarUrl}
                  className="text-sm font-medium text-green-700 dark:text-[#25D366] hover:underline disabled:opacity-50 disabled:no-underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] rounded"
                >
                  {avatarSyncBusy === "push" ? t.avatarSyncWorking : t.avatarPushToWhatsapp}
                </button>
              )}
            </div>
            <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">
              {bot?.coexistence ? t.avatarPushCoexistenceHint : t.avatarPushHint}
            </p>
            {avatarSyncMessage && (
              <p
                role={avatarSyncMessage.kind === "err" ? "alert" : "status"}
                className={`text-xs mt-1 ${
                  avatarSyncMessage.kind === "ok"
                    ? "text-green-700 dark:text-green-400"
                    : "text-red-600 dark:text-red-400"
                }`}
              >
                {avatarSyncMessage.text}
              </p>
            )}
          </div>
        )}

        {/* Reply Mode */}
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-2">{t.replyMode}</label>
          <div className="space-y-2">
            <label className="flex items-center gap-2 cursor-pointer">
              <input
                type="radio"
                name="replyMode"
                checked={form.replyMode === "ALL"}
                onChange={() => setForm({ ...form, replyMode: "ALL" })}
                className="accent-[#25D366]"
              />
              <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.replyAll}</span>
              <span className="text-xs text-zinc-500 dark:text-zinc-400">— {t.replyAllDesc}</span>
            </label>
            <label className="flex items-center gap-2 cursor-pointer">
              <input
                type="radio"
                name="replyMode"
                checked={form.replyMode === "SELF_ONLY"}
                onChange={() => setForm({ ...form, replyMode: "SELF_ONLY" })}
                className="accent-[#25D366]"
              />
              <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.selfOnly}</span>
              <span className="text-xs text-zinc-500 dark:text-zinc-400">— {t.selfOnlyDesc}</span>
            </label>
            <label className="flex items-center gap-2 cursor-pointer">
              <input
                type="radio"
                name="replyMode"
                checked={form.replyMode === "WHITELIST"}
                onChange={() => setForm({ ...form, replyMode: "WHITELIST" })}
                className="accent-[#25D366]"
              />
              <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.whitelist}</span>
              <span className="text-xs text-zinc-500 dark:text-zinc-400">— {t.whitelistDesc}</span>
            </label>
          </div>
        </div>

        {/* Whitelist Numbers */}
        {form.replyMode === "WHITELIST" && (
          <div>
            <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-2">{t.whitelistNumbers}</label>
            <div className="flex gap-2 mb-2">
              <input
                type="text"
                placeholder="+5511999999999"
                value={newNumber}
                onChange={(e) => { setNewNumber(e.target.value); setNumberError(""); }}
                onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); handleAddNumber(); } }}
                className="flex-1 border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
              />
              <button
                type="button"
                onClick={handleAddNumber}
                className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors"
              >
                {t.addNumber}
              </button>
            </div>
            {numberError && <p className="text-xs text-red-600 dark:text-red-400 mb-2">{numberError}</p>}
            {form.whitelistNumbers.length === 0 && (
              <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.noNumbersYet}</p>
            )}
            <div className="space-y-1">
              {form.whitelistNumbers.map((num) => (
                <div key={num} className="flex items-center justify-between bg-zinc-50 dark:bg-zinc-800/50 rounded-lg px-3 py-2">
                  <span className="text-sm font-mono text-zinc-700 dark:text-zinc-200">{num}</span>
                  <button
                    type="button"
                    onClick={() => handleRemoveNumber(num)}
                    className="text-red-500 text-xs hover:text-red-700 dark:hover:text-red-400 font-medium"
                  >
                    {t.remove}
                  </button>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Muted contacts (spec 2026-09-09): the other half of "who does the bot answer".
            Saves immediately, not part of this form's Save button. */}
        <ContactsCard botId={id} coexistence={Boolean(bot?.coexistence)} />

        {/* Bot Language */}
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.botLanguage}</label>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.botLanguageDesc}</p>
          <select
            value={form.language}
            onChange={(e) => setForm({ ...form, language: e.target.value })}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors bg-white dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          >
            <option value="es">Español</option>
            <option value="en">English</option>
          </select>
        </div>

        {/* Business timezone (V104): the clock every feature falls back to. The per-feature
            timezone fields below override it for their own feature only. */}
        <div>
          <label htmlFor="bot-timezone" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.botTimezone}
          </label>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.botTimezoneDesc}</p>
          <select
            id="bot-timezone"
            value={TIMEZONE_OPTIONS.includes(form.timezone) ? form.timezone : "__custom"}
            onChange={(e) => {
              if (e.target.value !== "__custom") setForm({ ...form, timezone: e.target.value });
            }}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors bg-white dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          >
            {TIMEZONE_OPTIONS.map((tz) => (
              <option key={tz} value={tz}>{tz}</option>
            ))}
            {!TIMEZONE_OPTIONS.includes(form.timezone) && (
              <option value="__custom">{form.timezone}</option>
            )}
          </select>
        </div>

        {/* Bot Category (vertical / use case) — the sharing boundary for automations.
            HR flavor: every bot is category HR, locked platform-side. */}
        {!IS_HR && (
        <div>
          <label htmlFor="bot-category" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.categoryLabel}
          </label>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.categoryHelp}</p>
          <select
            id="bot-category"
            value={form.category}
            onChange={(e) => setForm({ ...form, category: e.target.value })}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors bg-white dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          >
            <option value="GENERAL">{t.categoryGeneral}</option>
            <option value="FOOD">{t.categoryFood}</option>
            <option value="HR">{t.categoryHR}</option>
            <option value="HAIRDRESSER">{t.categoryHairdresser}</option>
          </select>
        </div>
        )}

        {/* Business profile (V105): facts the bot states as its own, plus the website brief.
            Same <form>, same Save button. */}
        <div className="border-t border-zinc-100 dark:border-zinc-800 pt-5">
          <h3 className="font-semibold mb-1">{t.businessProfile}</h3>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-4">{t.businessProfileDesc}</p>

          <div className="space-y-4">
            <div>
              <label htmlFor="business-description" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.businessDescription}</label>
              <textarea
                id="business-description"
                rows={2}
                maxLength={500}
                placeholder={t.businessDescriptionPlaceholder}
                value={form.businessDescription}
                onChange={(e) => setForm({ ...form, businessDescription: e.target.value })}
                className={`${inputCls} resize-none`}
              />
              <p className="text-xs text-zinc-400 mt-1 text-right">{form.businessDescription.length}/500</p>
            </div>

            <div>
              <label htmlFor="business-website" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.businessWebsite}</label>
              <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.businessWebsiteDesc}</p>
              <input
                id="business-website"
                type="url"
                placeholder="https://example.com"
                value={form.businessWebsite}
                onChange={(e) => setForm({ ...form, businessWebsite: e.target.value })}
                className={inputCls}
              />
              {bot?.businessWebsite && (
                <div className="mt-2 flex flex-wrap items-center gap-2">
                  {bot.websiteKnowledgeStatus === "PENDING" && (
                    <span className="inline-flex items-center rounded-full border border-zinc-200 dark:border-zinc-700 px-2.5 py-0.5 text-xs text-zinc-600 dark:text-zinc-300">
                      {t.websiteKnowledgePending}
                    </span>
                  )}
                  {bot.websiteKnowledgeStatus === "READY" && (
                    <span className="inline-flex items-center rounded-full border border-[#25D366]/40 bg-[#25D366]/10 px-2.5 py-0.5 text-xs text-[#0f6b34] dark:text-[#25D366]">
                      {t.websiteKnowledgeReady} {bot.websiteFetchedAt ? new Date(bot.websiteFetchedAt).toLocaleString() : ""}
                    </span>
                  )}
                  {bot.websiteKnowledgeStatus === "FAILED" && (
                    <span className="inline-flex items-center rounded-full border border-red-200 dark:border-red-900 px-2.5 py-0.5 text-xs text-red-600 dark:text-red-400" title={bot.websiteFetchError || ""}>
                      {t.websiteKnowledgeFailed}{bot.websiteFetchError ? ` · ${bot.websiteFetchError}` : ""}
                    </span>
                  )}
                  <button
                    type="button"
                    onClick={handleWebsiteRefresh}
                    disabled={websiteRefreshing || bot.websiteKnowledgeStatus === "PENDING" || form.businessWebsite !== bot.businessWebsite}
                    title={form.businessWebsite !== bot.businessWebsite ? t.websiteKnowledgeSaveFirst : undefined}
                    className="text-xs font-medium text-zinc-700 dark:text-zinc-200 border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-1 hover:border-[#25D366] disabled:opacity-50 disabled:cursor-not-allowed transition-colors"
                  >
                    {t.websiteKnowledgeRefresh}
                  </button>
                  {bot.websiteKnowledgeStatus === "READY" && bot.websiteKnowledge && (
                    <button
                      type="button"
                      onClick={() => setWebsiteBriefOpen((o) => !o)}
                      className="text-xs font-medium text-[#0f6b34] dark:text-[#25D366] hover:underline"
                    >
                      {websiteBriefOpen ? t.websiteKnowledgeHide : t.websiteKnowledgeShow}
                    </button>
                  )}
                </div>
              )}
              {websiteRefreshError && <p className="text-xs text-red-600 dark:text-red-400 mt-1">{websiteRefreshError}</p>}
              {websiteBriefOpen && bot?.websiteKnowledge && (
                <pre className="mt-2 max-h-80 overflow-auto whitespace-pre-wrap font-sans text-xs leading-relaxed bg-zinc-50 dark:bg-zinc-800/50 border border-zinc-100 dark:border-zinc-800 rounded-lg p-3 text-zinc-700 dark:text-zinc-200">
                  {bot.websiteKnowledge}
                </pre>
              )}
            </div>

            <div>
              <label htmlFor="business-street" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.businessStreet}</label>
              <input id="business-street" type="text" maxLength={200} value={form.businessStreet}
                onChange={(e) => setForm({ ...form, businessStreet: e.target.value })} className={inputCls} />
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
              <div className="sm:col-span-2">
                <label htmlFor="business-city" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.businessCity}</label>
                <input id="business-city" type="text" maxLength={120} value={form.businessCity}
                  onChange={(e) => setForm({ ...form, businessCity: e.target.value })} className={inputCls} />
              </div>
              <div>
                <label htmlFor="business-postal" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.businessPostalCode}</label>
                <input id="business-postal" type="text" maxLength={20} value={form.businessPostalCode}
                  onChange={(e) => setForm({ ...form, businessPostalCode: e.target.value })} className={inputCls} />
              </div>
            </div>

            <div>
              <label htmlFor="business-phone" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.businessPhone}</label>
              <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.businessPhoneDesc}</p>
              <input id="business-phone" type="tel" placeholder="+34964123456" value={form.businessPhone}
                onChange={(e) => setForm({ ...form, businessPhone: e.target.value.replace(/\s+/g, "") })} className={inputCls} />
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <label htmlFor="business-instagram" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.businessInstagram}</label>
                <input id="business-instagram" type="text" maxLength={31}
                  placeholder={bot?.instagramUsername ? `@${bot.instagramUsername}` : "@yourbusiness"}
                  value={form.businessInstagram}
                  onChange={(e) => setForm({ ...form, businessInstagram: e.target.value })} className={inputCls} />
              </div>
              <div>
                <label htmlFor="business-maps" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.businessMapsUrl}</label>
                <input id="business-maps" type="url" placeholder="https://maps.app.goo.gl/…" value={form.businessMapsUrl}
                  onChange={(e) => setForm({ ...form, businessMapsUrl: e.target.value })} className={inputCls} />
              </div>
            </div>
          </div>
        </div>

        {/* Knowledge documents (DOCUMENT-type bot_assets; N per bot). They sit next to the
            personality and the business profile because together they are what the bot knows,
            on every channel and for the owner agent. Upload/remove persist immediately — the
            Save button below does not touch them. */}
        <div className="border-t border-zinc-100 dark:border-zinc-800 pt-5">
          <h3 className="font-semibold mb-1">{t.knowledgeDocuments}</h3>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-3">{t.knowledgeDocumentsDesc}</p>
          <div className="flex gap-2 mb-2">
            <input
              ref={documentInputRef}
              type="file"
              accept=".pdf,.txt,.md,.csv,application/pdf,text/plain,text/markdown,text/csv,text/x-markdown"
              onChange={(e) => {
                const f = e.target.files?.[0];
                if (f) handleDocumentUpload(f);
              }}
              disabled={documentUploading}
              className="flex-1 text-sm text-zinc-600 dark:text-zinc-300 file:mr-3 file:rounded-lg file:border-0 file:bg-[#25D366] file:text-[#052e16] file:text-sm file:font-medium file:px-3 file:py-2 file:cursor-pointer file:hover:bg-[#1ebe5d] disabled:opacity-50"
            />
          </div>
          {documentUploading && <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.uploading}</p>}
          {documentError && <p className="text-xs text-red-600 dark:text-red-400 mb-2">{documentError}</p>}
          {documents.length === 0 && !documentUploading && (
            <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.noDocumentsYet}</p>
          )}
          <div className="space-y-1">
            {documents.map((doc) => (
              <div key={doc.id} className="flex items-center justify-between bg-zinc-50 dark:bg-zinc-800/50 rounded-lg px-3 py-2">
                <div className="flex flex-col min-w-0 mr-2">
                  <a
                    href={doc.document.publicUrl}
                    target="_blank"
                    rel="noreferrer"
                    className="text-sm text-zinc-700 dark:text-zinc-200 truncate hover:underline"
                  >
                    {doc.document.originalFilename}
                  </a>
                  <span className="text-xs text-zinc-500 dark:text-zinc-400">
                    {doc.document.contentType} · {formatBytes(doc.document.sizeBytes)}
                  </span>
                </div>
                <button
                  type="button"
                  onClick={() => handleDocumentDelete(doc.id)}
                  className="text-red-500 text-xs hover:text-red-700 dark:hover:text-red-400 font-medium shrink-0"
                >
                  {t.remove}
                </button>
              </div>
            ))}
          </div>
        </div>

        <AssistantNotes botId={id} />

        {/* Daily Message Limit */}
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.dailyMessageLimit}</label>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.dailyMessageLimitDesc}</p>
          <input
            type="number"
            min="1"
            placeholder={t.unlimited}
            value={form.dailyMessageLimit ?? ""}
            onChange={(e) => {
              const val = e.target.value;
              setForm({ ...form, dailyMessageLimit: val === "" ? null : parseInt(val, 10) });
            }}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
        </div>

        {/* Notification Email */}
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.notificationEmail}</label>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.notificationEmailDesc}</p>
          <input
            type="email"
            placeholder={t.notificationEmailPlaceholder}
            value={form.notificationEmail}
            onChange={(e) => { setForm({ ...form, notificationEmail: e.target.value }); setEmailError(""); }}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
          {emailError && <p className="text-xs text-red-600 dark:text-red-400 mt-1">{emailError}</p>}
        </div>

        {/* Email Allowlist */}
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{t.emailAllowlist}</label>
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{t.emailAllowlistDesc}</p>
          <div className="flex gap-2 mb-2">
            <input
              type="email"
              placeholder={t.emailAllowlistPlaceholder}
              value={newAllowlistEmail}
              onChange={(e) => { setNewAllowlistEmail(e.target.value); setAllowlistError(""); }}
              onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); handleAddAllowlistEmail(); } }}
              className="flex-1 border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
            />
            <button
              type="button"
              onClick={handleAddAllowlistEmail}
              className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors"
            >
              {t.addEmail}
            </button>
          </div>
          {allowlistError && <p className="text-xs text-red-600 dark:text-red-400 mb-2">{allowlistError}</p>}
          {form.emailAllowlist.length === 0 && (
            <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.noEmailsYet}</p>
          )}
          <div className="space-y-1">
            {form.emailAllowlist.map((email) => (
              <div key={email} className="flex items-center justify-between bg-zinc-50 dark:bg-zinc-800/50 rounded-lg px-3 py-2">
                <span className="text-sm font-mono text-zinc-700 dark:text-zinc-200 truncate mr-2">{email}</span>
                <button
                  type="button"
                  onClick={() => handleRemoveAllowlistEmail(email)}
                  className="text-red-500 text-xs hover:text-red-700 dark:hover:text-red-400 font-medium shrink-0"
                >
                  {t.remove}
                </button>
              </div>
            ))}
          </div>
        </div>

        <button
          type="submit"
          disabled={saving || petRenderOwed}
          className="w-full bg-[#25D366] text-[#052e16] font-semibold py-3 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950 disabled:opacity-50"
        >
          {saving ? t.saving : t.saveChanges}
        </button>
        {saveMessage && (
          <p
            role="status"
            className={`text-sm ${
              saveMessage.kind === "ok"
                ? "text-green-700 dark:text-green-400"
                : "text-red-600 dark:text-red-400"
            }`}
          >
            {saveMessage.text}
          </p>
        )}
      </form>
      )}

      {tab === "catalog" && (
      /* Catalog — the bot's Meta product catalog (a CATALOG-type bot_asset, 1:1). Knowledge
            documents are bot_assets too but render under General, next to the profile. */
      <div className="mb-6">
        <CatalogAssetCard botId={id} onProductCountChange={setCatalogProductCount} />
      </div>
      )}

      {tab === "integrations" && (
      <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 mb-6">
        <h2 className="font-semibold mb-4">{t.integrations}</h2>
        <div className="space-y-3">
          {[
            { type: "GOOGLE_CALENDAR", label: "Google Calendar", connectLabel: t.connectCalendar },
          ].map(({ type, label, connectLabel }) => {
            const integration = bot.integrations.find((i) => i.type === type);
            const isConnected = integration?.enabled ?? false;
            // Calendar picker: while connected the row grows a select with the account's writable
            // calendars. Absent choice = primary, which is what every older connection uses.
            const primaryOption = calendarOptions?.find((c) => c.primary) ?? null;
            const selectedCalendarId =
              integration?.calendarId ?? primaryOption?.id ?? calendarOptions?.[0]?.id ?? "";
            return (
              <div key={type} className={`${integrationRowClass(isConnected)} flex-col items-stretch`}>
                <div className="flex items-center justify-between gap-3">
                  <div className="flex items-center gap-3 min-w-0">
                    <IntegrationIcon type={type} />
                    <div className="min-w-0">
                      <div className="text-sm font-medium text-zinc-900 dark:text-zinc-100">{label}</div>
                      <span className={integrationPillClass(isConnected)}>
                        {isConnected ? t.integrationConnected : t.integrationNotConnected}
                      </span>
                    </div>
                  </div>
                  {isConnected ? (
                    <button
                      onClick={() => disconnectIntegration(type)}
                      className="shrink-0 text-sm text-red-600 hover:text-red-700 dark:text-red-400 dark:hover:text-red-300 font-medium"
                    >
                      {t.disconnect}
                    </button>
                  ) : (
                    <button
                      onClick={() => googleConnect.startFor("GOOGLE_CALENDAR")}
                      disabled={googleOff}
                      title={googleOff ? t.featureOffGoogle : undefined}
                      className="shrink-0 text-sm bg-[#25D366] text-[#052e16] font-medium px-3 py-1.5 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
                    >
                      {connectLabel}
                    </button>
                  )}
                </div>
                {isConnected && type === "GOOGLE_CALENDAR" && (
                  <div className="mt-3 border-t border-green-200/70 dark:border-green-900/40 pt-3">
                    <label
                      htmlFor="google-calendar-picker"
                      className="block text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-1"
                    >
                      {t.calendarPickerLabel}
                    </label>
                    {calendarLoadError ? (
                      <div className="flex items-center justify-between gap-3">
                        <p className="text-sm text-red-600 dark:text-red-400">
                          {t.calendarPickerLoadError}
                          {integration?.calendarName ? ` (${integration.calendarName})` : ""}
                        </p>
                        <button
                          type="button"
                          onClick={fetchCalendarOptions}
                          className="shrink-0 text-sm font-medium text-zinc-700 hover:text-zinc-900 dark:text-zinc-300 dark:hover:text-zinc-100"
                        >
                          {t.retry}
                        </button>
                      </div>
                    ) : (
                      <select
                        id="google-calendar-picker"
                        value={selectedCalendarId}
                        disabled={calendarOptions === null || calendarSaving}
                        onChange={(e) => chooseCalendar(e.target.value)}
                        className={inputCls}
                      >
                        {calendarOptions === null ? (
                          <option value="">{t.loading}</option>
                        ) : (
                          calendarOptions.map((c) => (
                            <option key={c.id} value={c.id}>
                              {c.primary ? `${c.name} · ${t.calendarPickerPrimary}` : c.name}
                            </option>
                          ))
                        )}
                      </select>
                    )}
                    <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400" role="status">
                      {calendarSavedAt ? (
                        <span className="text-green-700 dark:text-green-400">{t.calendarPickerSaved}</span>
                      ) : (
                        t.calendarPickerHelp
                      )}
                    </p>
                  </div>
                )}
              </div>
            );
          })}
          {/* Email — one card, two connection methods for the same capability (send_email, and
              optionally inbox reading): Google sign-in (OAuth, send-only) or an app password
              (SMTP + optional IMAP). Consolidates what used to be a separate Gmail row and a
              separate SMTP card, since to an owner these are one decision, not two integrations. */}
          {(() => {
            const gmail = bot.integrations.find((i) => i.type === "GMAIL");
            const smtp = bot.integrations.find((i) => i.type === "SMTP");
            const gmailConnected = gmail?.enabled ?? false;
            const smtpConnected = smtp?.enabled ?? false;
            const imapOn = smtp?.imapEnabled ?? false;
            const anyConnected = gmailConnected || smtpConnected;
            const isGmailHost = /gmail/i.test(smtpForm.host);
            const inputClass =
              "text-sm px-2 py-1.5 rounded-lg border border-zinc-200 dark:border-zinc-700 bg-white dark:bg-zinc-800 outline-none focus:ring-2 focus:ring-[#25D366]";
            const outlineButtonClass =
              "text-sm border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 font-medium px-3 py-1.5 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors";
            const smallOutlineButtonClass =
              "shrink-0 text-xs font-medium px-2.5 py-1 rounded-lg border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors";
            const smallDisconnectClass =
              "shrink-0 text-xs text-red-600 hover:text-red-700 dark:text-red-400 dark:hover:text-red-300 font-medium";
            return (
              <div className={`${integrationRowClass(anyConnected)} flex-col items-stretch`}>
                <div className="flex items-center justify-between gap-3">
                  <div className="flex items-center gap-3 min-w-0">
                    <IntegrationIcon type="GMAIL" />
                    <div className="min-w-0">
                      <div className="text-sm font-medium text-zinc-900 dark:text-zinc-100">{t.emailCardLabel}</div>
                      <span className={integrationPillClass(anyConnected)}>
                        {anyConnected ? t.integrationConnected : t.integrationNotConnected}
                      </span>
                    </div>
                  </div>
                </div>

                {/* Nothing connected: the two entry points. */}
                {!anyConnected && (
                  <div className="mt-3 flex flex-wrap gap-2">
                    <button
                      type="button"
                      onClick={() => googleConnect.startFor("GMAIL")}
                      disabled={googleOff}
                      title={googleOff ? t.featureOffGoogle : undefined}
                      className="text-sm bg-[#25D366] text-[#052e16] font-medium px-3 py-1.5 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
                    >
                      {t.emailConnectGoogle}
                    </button>
                    <button
                      type="button"
                      onClick={() => { setSmtpError(null); setSmtpFormOpen((v) => !v); }}
                      className={outlineButtonClass}
                    >
                      {smtpFormOpen ? t.cancel : t.emailConnectAppPassword}
                    </button>
                    {googleOff && (
                      <p className="basis-full text-xs text-zinc-500 dark:text-zinc-400">{t.featureOffGoogle}</p>
                    )}
                  </div>
                )}

                {/* One status line per connected method, each with its own labeled Disconnect. */}
                {(gmailConnected || smtpConnected) && (
                  <div className="mt-2 space-y-1.5">
                    {gmailConnected && (
                      <div className="flex items-center justify-between gap-3">
                        <span className="text-xs text-zinc-600 dark:text-zinc-300">{t.emailGoogleSendOnly}</span>
                        <button
                          type="button"
                          onClick={() => disconnectIntegration("GMAIL")}
                          className={smallDisconnectClass}
                        >
                          {t.emailDisconnectGoogle}
                        </button>
                      </div>
                    )}
                    {smtpConnected && (
                      <div className="flex items-center justify-between gap-3">
                        <span className="text-xs text-zinc-600 dark:text-zinc-300">
                          {imapOn ? t.emailAppPasswordReadingOn : t.emailAppPasswordSendOnly}
                        </span>
                        <button
                          type="button"
                          onClick={() => disconnectIntegration("SMTP")}
                          className={smallDisconnectClass}
                        >
                          {t.emailDisconnectAppPassword}
                        </button>
                      </div>
                    )}
                  </div>
                )}

                {/* Gmail-only: offer the upgrade to inbox reading via an app password. */}
                {gmailConnected && !smtpConnected && (
                  <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
                    <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.emailUpgradeHint}</p>
                    <button
                      type="button"
                      onClick={openSmtpFormForGmailUpgrade}
                      className={smallOutlineButtonClass}
                    >
                      {t.emailEnableReading}
                    </button>
                  </div>
                )}

                {/* App password connected, reading off: a standalone IMAP-only form — same
                    account, never asks for the password again. */}
                {smtpConnected && !imapOn && (
                  <div className="mt-2">
                    {gmailConnected && (
                      <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-1">{t.emailGoogleSendsUntilReadingOn}</p>
                    )}
                    <button
                      type="button"
                      onClick={() => { setImapError(null); setImapFormOpen((v) => !v); }}
                      className={smallOutlineButtonClass}
                    >
                      {imapFormOpen ? t.cancel : t.emailEnableReading}
                    </button>
                    {imapFormOpen && (
                      <form onSubmit={submitImap} className="mt-2 space-y-2 rounded-lg border border-zinc-200/80 dark:border-zinc-700 bg-white dark:bg-zinc-900 p-3">
                        <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.smtpImapHelp}</p>
                        <div>
                          <p className="text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-1">{t.smtpPresetsLabel}</p>
                          <div className="flex flex-wrap gap-1.5">
                            {(Object.keys(SMTP_PRESETS) as (keyof typeof SMTP_PRESETS)[]).map((key) => (
                              <button
                                key={key}
                                type="button"
                                onClick={() => applyImapPreset(key)}
                                className="text-xs font-medium px-2.5 py-1 rounded-lg border border-zinc-200 dark:border-zinc-700 text-zinc-600 dark:text-zinc-300 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
                              >
                                {SMTP_PRESETS[key].label}
                              </button>
                            ))}
                          </div>
                        </div>
                        <div className="grid gap-2 sm:grid-cols-2">
                          <input
                            required placeholder={t.smtpImapHost}
                            value={imapForm.imapHost}
                            onChange={(e) => setImapForm({ ...imapForm, imapHost: e.target.value })}
                            className={`${inputClass} sm:col-span-2`}
                          />
                          <input
                            required type="number" min={1} max={65535} placeholder={t.smtpImapPort}
                            value={imapForm.imapPort}
                            onChange={(e) => setImapForm({ ...imapForm, imapPort: e.target.value })}
                            className={inputClass}
                          />
                          <select
                            value={imapForm.imapSecurity}
                            onChange={(e) => setImapForm({ ...imapForm, imapSecurity: e.target.value })}
                            className={inputClass}
                          >
                            <option value="SSL">SSL/TLS (993)</option>
                            <option value="STARTTLS">STARTTLS</option>
                            <option value="NONE">{t.smtpSecurityNone}</option>
                          </select>
                        </div>
                        {imapError && <p className="text-xs text-red-600 dark:text-red-400">{imapError}</p>}
                        <button
                          type="submit" disabled={imapSaving}
                          className="text-sm bg-[#25D366] text-[#052e16] font-medium px-3 py-1.5 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-60"
                        >
                          {imapSaving ? t.smtpVerifying : t.smtpSaveCta}
                        </button>
                      </form>
                    )}
                  </div>
                )}

                {/* App password connected, reading on: the hint changes when Google is also
                    connected, since the backend then prefers the IMAP-enabled SMTP row for
                    both sending and reading. */}
                {smtpConnected && imapOn && (
                  <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
                    <p className="text-xs text-green-700 dark:text-[#25D366]">
                      {gmailConnected ? t.emailBothConnectedHint : t.emailReadingOnNote}
                    </p>
                    <button
                      type="button"
                      onClick={disableImapReading}
                      className={smallOutlineButtonClass}
                    >
                      {t.emailDisableReading}
                    </button>
                  </div>
                )}

                {/* App-password connect/upgrade form — shared by a fresh connect (Step 1's
                    "Connect with app password") and the Gmail-only upgrade path, which
                    pre-fills it via openSmtpFormForGmailUpgrade. */}
                {!smtpConnected && smtpFormOpen && (
                  <form onSubmit={submitSmtp} className="mt-3 space-y-2 rounded-lg border border-zinc-200/80 dark:border-zinc-700 bg-white dark:bg-zinc-900 p-3">
                    <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.smtpHelp}</p>
                    <div>
                      <p className="text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-1">{t.smtpPresetsLabel}</p>
                      <div className="flex flex-wrap gap-1.5">
                        {(Object.keys(SMTP_PRESETS) as (keyof typeof SMTP_PRESETS)[]).map((key) => (
                          <button
                            key={key}
                            type="button"
                            onClick={() => applySmtpPreset(key)}
                            className="text-xs font-medium px-2.5 py-1 rounded-lg border border-zinc-200 dark:border-zinc-700 text-zinc-600 dark:text-zinc-300 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
                          >
                            {SMTP_PRESETS[key].label}
                          </button>
                        ))}
                      </div>
                    </div>
                    <div className="grid gap-2 sm:grid-cols-2">
                      <input
                        required placeholder={t.smtpHost}
                        value={smtpForm.host}
                        onChange={(e) => setSmtpForm({ ...smtpForm, host: e.target.value })}
                        className={`${inputClass} sm:col-span-2`}
                      />
                      <input
                        required type="number" min={1} max={65535} placeholder={t.smtpPort}
                        value={smtpForm.port}
                        onChange={(e) => setSmtpForm({ ...smtpForm, port: e.target.value })}
                        className={inputClass}
                      />
                      <select
                        value={smtpForm.security}
                        onChange={(e) => setSmtpForm({ ...smtpForm, security: e.target.value })}
                        className={inputClass}
                      >
                        <option value="STARTTLS">STARTTLS (587)</option>
                        <option value="SSL">SSL/TLS (465)</option>
                        <option value="NONE">{t.smtpSecurityNone}</option>
                      </select>
                      <input
                        required placeholder={t.smtpUsername}
                        value={smtpForm.username}
                        onChange={(e) => setSmtpForm({ ...smtpForm, username: e.target.value })}
                        className={inputClass}
                      />
                      <input
                        required type="password" placeholder={t.smtpPassword}
                        value={smtpForm.password}
                        onChange={(e) => setSmtpForm({ ...smtpForm, password: e.target.value })}
                        className={inputClass}
                      />
                      {isGmailHost && (
                        <p className="text-xs text-zinc-500 dark:text-zinc-400 sm:col-span-2">
                          {t.smtpAppPasswordHelp}{" "}
                          <a
                            href="https://myaccount.google.com/apppasswords"
                            target="_blank" rel="noopener noreferrer"
                            className="text-green-700 dark:text-[#25D366] underline"
                          >
                            {t.smtpAppPasswordLink}
                          </a>
                        </p>
                      )}
                      <input
                        type="email" placeholder={t.smtpFrom}
                        value={smtpForm.fromAddress}
                        onChange={(e) => setSmtpForm({ ...smtpForm, fromAddress: e.target.value })}
                        className={`${inputClass} sm:col-span-2`}
                      />
                    </div>
                    <label className="flex items-center gap-2 text-sm text-zinc-700 dark:text-zinc-300 pt-1">
                      <input
                        type="checkbox"
                        checked={smtpForm.imapEnabled}
                        onChange={(e) => setSmtpForm({ ...smtpForm, imapEnabled: e.target.checked })}
                        className="h-4 w-4 rounded border-zinc-300 dark:border-zinc-600 text-[#25D366] focus:ring-2 focus:ring-[#25D366]"
                      />
                      {t.smtpImapToggle}
                    </label>
                    {smtpForm.imapEnabled && (
                      <div className="grid gap-2 sm:grid-cols-2">
                        <p className="text-xs text-zinc-500 dark:text-zinc-400 sm:col-span-2">{t.smtpImapHelp}</p>
                        <input
                          required placeholder={t.smtpImapHost}
                          value={smtpForm.imapHost}
                          onChange={(e) => setSmtpForm({ ...smtpForm, imapHost: e.target.value })}
                          className={`${inputClass} sm:col-span-2`}
                        />
                        <input
                          required type="number" min={1} max={65535} placeholder={t.smtpImapPort}
                          value={smtpForm.imapPort}
                          onChange={(e) => setSmtpForm({ ...smtpForm, imapPort: e.target.value })}
                          className={inputClass}
                        />
                        <select
                          value={smtpForm.imapSecurity}
                          onChange={(e) => setSmtpForm({ ...smtpForm, imapSecurity: e.target.value })}
                          className={inputClass}
                        >
                          <option value="SSL">SSL/TLS (993)</option>
                          <option value="STARTTLS">STARTTLS</option>
                          <option value="NONE">{t.smtpSecurityNone}</option>
                        </select>
                      </div>
                    )}
                    {smtpError && <p className="text-xs text-red-600 dark:text-red-400">{smtpError}</p>}
                    <div className="flex items-center gap-2">
                      <button
                        type="submit" disabled={smtpSaving}
                        className="text-sm bg-[#25D366] text-[#052e16] font-medium px-3 py-1.5 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-60"
                      >
                        {smtpSaving ? t.smtpVerifying : t.smtpSaveCta}
                      </button>
                      <button
                        type="button"
                        onClick={() => setSmtpFormOpen(false)}
                        className="text-sm text-zinc-500 dark:text-zinc-400 font-medium px-3 py-1.5 hover:text-zinc-700 dark:hover:text-zinc-200 transition-colors"
                      >
                        {t.cancel}
                      </button>
                    </div>
                  </form>
                )}
              </div>
            );
          })()}
          {/* Stripe — user-scoped Stripe Connect OAuth. No per-bot disconnect today;
              status comes from /api/stripe/connect/status (StripeConnectedAccount), not
              the bot.integrations table that backs Google services above. */}
          <div className={integrationRowClass(stripeStatus?.connected ?? false)}>
            <div className="flex items-center gap-3 min-w-0">
              <IntegrationIcon type="STRIPE" />
              <div className="min-w-0">
                <div className="text-sm font-medium text-zinc-900 dark:text-zinc-100">Stripe</div>
                <span className={integrationPillClass(stripeStatus?.connected ?? false)}>
                  {stripeStatus?.connected
                    ? `${t.integrationConnected}${stripeStatus.livemode ? "" : " (test)"}`
                    : t.integrationNotConnected}
                </span>
                {stripeOff && !stripeStatus?.connected && (
                  <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.featureOffStripeConnect}</p>
                )}
              </div>
            </div>
            {stripeStatus?.connected ? (
              <button
                type="button"
                onClick={disconnectStripe}
                className="shrink-0 text-sm text-red-600 hover:text-red-700 dark:text-red-400 dark:hover:text-red-300 font-medium"
              >
                {t.disconnect}
              </button>
            ) : stripeOff ? (
              <button
                type="button"
                disabled
                className="shrink-0 text-sm bg-[#635BFF] text-white font-medium px-3 py-1.5 rounded-lg opacity-50 cursor-not-allowed"
              >
                {t.connectStripe}
              </button>
            ) : (
              // A full-page navigation to an API route that redirects to Stripe, not a client route.
              // eslint-disable-next-line @next/next/no-html-link-for-pages
              <a
                href="/api/stripe/connect/authorize"
                className="shrink-0 text-sm bg-[#635BFF] text-white font-medium px-3 py-1.5 rounded-lg hover:bg-[#4d44e0] transition-colors"
              >
                {t.connectStripe}
              </a>
            )}
          </div>
        </div>
      </div>
      )}

      {/* Third-party integrations: outbound webhooks + public-API keys (INTEGRATIONS capability). */}
      {tab === "integrations" && hasIntegrationsApi && <IntegrationsApiPanel botId={id} />}

      {/* Per-bot WhatsApp admin access: the owner's own phone as a second door to the manager. */}
      {tab === "integrations" && (
        <AdminAccessCard botId={id} whatsappNumber={bot?.whatsappNumber ?? null} />
      )}

      {tab === "automations" && automationSubTab === null && automationCatalog.length > 0 && (
        <div className="mb-8 space-y-6">
          {AUTOMATION_CATEGORY_ORDER.filter((cat) =>
            automationCatalog.some((a) => a.category === cat),
          ).map((cat) => (
            <section key={cat}>
              <h3 className="text-xs font-semibold uppercase tracking-wide text-zinc-500 dark:text-zinc-400 mb-2">
                {AUTOMATION_CATEGORY_LABELS[cat] ? pick(AUTOMATION_CATEGORY_LABELS[cat], lang) : cat}
              </h3>
              <div className="grid gap-3 sm:grid-cols-2">
                {automationCatalog
                  .filter((a) => a.category === cat)
                  .map((a) => {
                    const subTab = AUTOMATION_SUBTAB[a.key];
                    // Ordering-mode conflict: batch pre-order (pledge) and à-la-carte catalog
                    // checkout are mutually exclusive (enforced server-side too). When the bot
                    // has catalog products, batch pre-order can't be enabled — flag it and
                    // disable Configure so the owner isn't sent to a panel that will 409.
                    const orderingConflict =
                      a.key === "batch-preorder" && catalogProductCount > 0 && !a.enabled;
                    const sample = AUTOMATION_SAMPLE_IMAGE[a.key];
                    return (
                      <div
                        key={a.key}
                        className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-4 flex flex-col gap-2"
                      >
                        {a.locked && sample && (
                          // 4:5 to match the artboard it was rendered from, so the teaser shows the
                          // real proportions of what the owner would be publishing. A committed
                          // static JPEG — next/image's optimizer would add nothing but a cache dir.
                          // eslint-disable-next-line @next/next/no-img-element
                          <img
                            src={sample}
                            alt=""
                            className="w-full aspect-[4/5] object-cover rounded-lg border border-zinc-100 dark:border-zinc-800 mb-1"
                          />
                        )}
                        <div className="flex items-start justify-between gap-2">
                          <span className="font-semibold text-zinc-900 dark:text-zinc-100">{automationDisplayName(a, lang)}</span>
                          <span className={`shrink-0 ${a.locked ? LOCKED_PILL_CLASS : statusPillClass(a.enabled)}`}>
                            {a.locked ? t.automationLocked : a.enabled ? t.statusOn : t.statusOff}
                          </span>
                        </div>
                        <p className="text-sm text-zinc-500 dark:text-zinc-400">{automationDescription(a, lang)}</p>
                        <ChannelBadges channels={a.channels} />
                        {a.locked && (
                          <button
                            type="button"
                            onClick={() => requestAutomationAccess(a)}
                            disabled={requestingAccess === a.key}
                            className="self-start text-sm font-medium text-green-700 dark:text-[#25D366] hover:underline rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50 disabled:no-underline"
                          >
                            {requestingAccess === a.key ? t.automationRequesting : t.automationRequestAccess}
                          </button>
                        )}
                        {a.locked && accessRequested === a.key && (
                          <p className="text-xs text-green-700 dark:text-[#25D366]">{t.automationRequestSent}</p>
                        )}
                        {orderingConflict && (
                          <p className="text-xs text-amber-700 dark:text-amber-400 bg-amber-50 dark:bg-amber-900/20 rounded-md px-2 py-1">
                            {t.batchConflictCatalog}
                          </p>
                        )}
                        {subTab && !orderingConflict && !a.locked && (
                          <button
                            type="button"
                            onClick={() => setAutomationSubTab(subTab)}
                            className="self-start text-sm font-medium text-green-700 dark:text-[#25D366] hover:underline rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
                          >
                            {t.configure}
                          </button>
                        )}
                      </div>
                    );
                  })}
              </div>
            </section>
          ))}
        </div>
      )}

      {tab === "automations" && automationSubTab === null && <SuggestAutomation botId={id} />}

      {tab === "automations" && automationSubTab !== null && (
        <button
          type="button"
          onClick={() => setAutomationSubTab(null)}
          className="mb-4 text-sm font-medium text-zinc-500 dark:text-zinc-400 hover:text-zinc-800 dark:hover:text-zinc-200"
        >
          {t.automationsBack}
        </button>
      )}

      {tab === "automations" && automationSubTab === null && (
        <nav className="flex flex-wrap gap-2 mb-6" aria-label="Automations">
          {(
            [
              { key: "reminders", label: t.dailyReminderTitle },
              ...(hasReferral
                ? ([{ key: "referral", label: t.referralCampaignTitle }] as const)
                : []),
              { key: "operatingHours", label: t.operatingHoursTitle },
              // Unconditional: vacation mode is ungated and applies to every bot category —
              // every business takes a holiday.
              { key: "vacationMode", label: t.vacationModeTitle },
              ...(hasFoodOrdering
                ? ([
                    { key: "orderCutoff", label: t.orderCutoffTitle },
                    { key: "batch", label: t.batchPreorderTitle },
                  ] as const)
                : []),
              ...(hasSurveys ? [{ key: "survey" as const, label: t.surveyTitle }] : []),
              ...(hasScheduledAnnouncements
                ? [{ key: "scheduledAnnouncements" as const, label: t.schedAnnTitle }]
                : []),
              ...(hasVoiceCalls
                ? [{ key: "voiceCalls" as const, label: t.voiceCallsTitle }]
                : []),
            ] as const
          ).map(({ key, label }) => {
            const active = automationSubTab === key;
            return (
              <button
                key={key}
                type="button"
                onClick={() => setAutomationSubTab(key)}
                className={`shrink-0 px-3 py-1.5 text-sm font-medium rounded-full border transition-colors ${
                  active
                    ? "border-[#25D366] bg-[#25D366] text-[#052e16]"
                    : "border-zinc-200 dark:border-zinc-700 text-zinc-600 dark:text-zinc-300 hover:text-zinc-900 dark:hover:text-white hover:border-zinc-300 dark:hover:border-zinc-600"
                }`}
              >
                {label}
              </button>
            );
          })}
        </nav>
      )}

      {tab === "automations" && automationSubTab === "reminders" && (
      <form
        onSubmit={handleSaveReminder}
        className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6"
      >
        <div>
          <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{t.dailyReminderTitle}</h2>
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.dailyReminderDescription}</p>
        </div>

        <label className="flex items-center gap-2 cursor-pointer">
          <input
            type="checkbox"
            checked={reminderForm.enabled}
            onChange={(e) => setReminderForm({ ...reminderForm, enabled: e.target.checked })}
            className="accent-[#25D366]"
          />
          <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.dailyReminderEnable}</span>
        </label>

        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.dailyReminderTimezone}
          </label>
          <input
            type="text"
            value={reminderForm.timezone}
            onChange={(e) => setReminderForm({ ...reminderForm, timezone: e.target.value })}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
        </div>

        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.dailyReminderInstruction}
          </label>
          <textarea
            rows={6}
            value={reminderForm.instruction}
            placeholder={t.dailyReminderInstructionPlaceholder}
            onChange={(e) => setReminderForm({ ...reminderForm, instruction: e.target.value })}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors resize-y font-mono dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
          <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.dailyReminderInstructionHelp}</p>
        </div>

        <div className="border-t border-zinc-100 dark:border-zinc-800 pt-4 space-y-3">
          <div>
            <p className="text-sm font-medium text-zinc-700 dark:text-zinc-200">{tpl.rtHeading}</p>
            <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-0.5">{tpl.rtHint}</p>
          </div>
          <div className="flex gap-3">
            <div className="flex-1">
              <label className="block text-xs font-medium text-zinc-600 dark:text-zinc-300 mb-1">{tpl.rtName}</label>
              <input
                value={reminderForm.templateName}
                onChange={(e) => setReminderForm({ ...reminderForm, templateName: e.target.value })}
                placeholder={tpl.namePlaceholder}
                className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
              />
              <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{tpl.rtNameHint}</p>
            </div>
            <div className="w-32">
              <label className="block text-xs font-medium text-zinc-600 dark:text-zinc-300 mb-1">{tpl.language}</label>
              <select
                value={reminderForm.templateLanguage}
                onChange={(e) => setReminderForm({ ...reminderForm, templateLanguage: e.target.value })}
                className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm bg-white dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
              >
                {TEMPLATE_LANGUAGES.map((l) => <option key={l} value={l}>{l}</option>)}
              </select>
            </div>
          </div>
          <div>
            <label className="block text-xs font-medium text-zinc-600 dark:text-zinc-300 mb-1">{tpl.rtParams}</label>
            <input
              value={reminderForm.templateParams}
              onChange={(e) => setReminderForm({ ...reminderForm, templateParams: e.target.value })}
              placeholder="{{name}}, ..."
              className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
            />
            <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{tpl.rtParamsHint}</p>
          </div>
          <div>
            <label className="block text-xs font-medium text-zinc-600 dark:text-zinc-300 mb-1">{tpl.rtMenuHeading}</label>
            <p className="mb-2 text-xs text-zinc-500 dark:text-zinc-400">{tpl.rtMenuHint}</p>
            <div className="space-y-1.5">
              {WEEKDAYS.map((d) => (
                <div key={d} className="flex items-center gap-2">
                  <span className="w-24 shrink-0 text-xs text-zinc-600 dark:text-zinc-300">{tpl.weekdayNames[d]}</span>
                  <input
                    value={reminderForm.weeklyValues[d] || ""}
                    onChange={(e) =>
                      setReminderForm((f) => ({
                        ...f,
                        weeklyValues: { ...f.weeklyValues, [d]: e.target.value },
                      }))
                    }
                    placeholder={tpl.rtMenuValuePlaceholder}
                    className="flex-1 border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                  />
                  {/* Per-portion price feeds the food-ordering pledge flow only */}
                  {hasFoodOrdering && (
                  <input
                    value={reminderForm.weeklyValuePrices[d] || ""}
                    onChange={(e) =>
                      setReminderForm((f) => ({
                        ...f,
                        weeklyValuePrices: { ...f.weeklyValuePrices, [d]: e.target.value },
                      }))
                    }
                    inputMode="decimal"
                    placeholder="€ / ración"
                    className="w-24 shrink-0 border border-zinc-200 dark:border-zinc-700 rounded-lg px-2 py-1.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                  />
                  )}
                </div>
              ))}
            </div>
          </div>
          <div>
            <label className="block text-xs font-medium text-zinc-600 dark:text-zinc-300 mb-1">{tpl.rtOverridesHeading}</label>
            <p className="mb-2 text-xs text-zinc-500 dark:text-zinc-400">{tpl.rtOverridesHint}</p>
            <div className="space-y-1.5">
              {reminderForm.dateOverrides.map((o, i) => (
                <div key={i} className="flex items-center gap-2">
                  <input
                    type="date"
                    value={o.date}
                    onChange={(e) =>
                      setReminderForm((f) => {
                        const next = [...f.dateOverrides];
                        next[i] = { ...next[i], date: e.target.value };
                        return { ...f, dateOverrides: next };
                      })
                    }
                    className="w-40 border border-zinc-200 dark:border-zinc-700 rounded-lg px-2 py-1.5 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                  />
                  <input
                    value={o.value}
                    onChange={(e) =>
                      setReminderForm((f) => {
                        const next = [...f.dateOverrides];
                        next[i] = { ...next[i], value: e.target.value };
                        return { ...f, dateOverrides: next };
                      })
                    }
                    placeholder={tpl.rtMenuValuePlaceholder}
                    className="flex-1 border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                  />
                  {hasFoodOrdering && (
                  <input
                    value={o.price}
                    onChange={(e) =>
                      setReminderForm((f) => {
                        const next = [...f.dateOverrides];
                        next[i] = { ...next[i], price: e.target.value };
                        return { ...f, dateOverrides: next };
                      })
                    }
                    inputMode="decimal"
                    placeholder="€ / ración"
                    className="w-24 shrink-0 border border-zinc-200 dark:border-zinc-700 rounded-lg px-2 py-1.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                  />
                  )}
                  <button
                    type="button"
                    onClick={() =>
                      setReminderForm((f) => ({
                        ...f,
                        dateOverrides: f.dateOverrides.filter((_, idx) => idx !== i),
                      }))
                    }
                    className="text-zinc-500 dark:text-zinc-400 hover:text-red-600 dark:hover:text-red-400 px-1.5"
                    aria-label={t.remove}
                  >
                    ✕
                  </button>
                </div>
              ))}
            </div>
            <button
              type="button"
              onClick={() =>
                setReminderForm((f) => ({
                  ...f,
                  dateOverrides: [...f.dateOverrides, { date: "", value: "", price: "" }],
                }))
              }
              className="mt-1.5 text-xs font-medium text-green-700 dark:text-[#25D366] hover:underline"
            >
              {tpl.rtAddOverride}
            </button>
          </div>
          <div>
            <label className="block text-xs font-medium text-zinc-600 dark:text-zinc-300 mb-1">{tpl.rtFeed}</label>
            <input
              value={reminderForm.feedUrl}
              onChange={(e) => setReminderForm({ ...reminderForm, feedUrl: e.target.value })}
              placeholder="https://example.com/today"
              className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
            />
            <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{tpl.rtFeedHint}</p>
          </div>
        </div>

        <div className="text-sm text-zinc-500 dark:text-zinc-400">
          {t.dailyReminderSubscribers}:{" "}
          <span className="font-medium text-zinc-900 dark:text-zinc-100">
            {reminderSubscriberCount ?? "—"}
          </span>
        </div>

        {reminderMessage && (
          <p
            className={`text-sm ${
              reminderMessage.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"
            }`}
          >
            {reminderMessage.text}
          </p>
        )}

        <button
          type="submit"
          disabled={reminderSaving}
          className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
        >
          {reminderSaving ? t.loading : t.dailyReminderSave}
        </button>
      </form>
      )}

      {tab === "automations" && hasReferral && automationSubTab === "referral" && (() => {
        // Referral campaign now uses the same generic, schema-driven config form as order-cutoff —
        // migrating it required no new frontend code, only a configSchema on the backend definition.
        const item = automationCatalog.find((a) => a.key === "referral-campaign");
        return item ? (
          <AutomationConfigForm botId={id} item={item} onSaved={fetchBot} />
        ) : null;
      })()}

      {tab === "automations" && hasSurveys && automationSubTab === "survey" && (
        <SurveyPanel botId={id} onSaved={fetchBot} />
      )}

      {tab === "automations" && hasAppointments && automationSubTab === "appointmentReminders" && (() => {
        // Same generic, schema-driven config form as order-cutoff and referral-campaign.
        const item = automationCatalog.find((a) => a.key === "appointment-reminders");
        return item ? (
          <AutomationConfigForm botId={id} item={item} onSaved={fetchBot} />
        ) : null;
      })()}

      {tab === "automations" &&
        hasScheduledAnnouncements &&
        automationSubTab === "scheduledAnnouncements" && (
          <ScheduledAnnouncementsPanel botId={id} />
        )}

      {tab === "automations" && hasVoiceCalls && automationSubTab === "voiceCalls" && (
        <VoiceCallsPanel botId={id} />
      )}

      {tab === "automations" && automationSubTab === "operatingHours" && (
      <form
        onSubmit={handleSaveHours}
        className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6"
      >
        <div>
          <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{t.operatingHoursTitle}</h2>
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.operatingHoursDescription}</p>
        </div>

        <label className="flex items-center gap-2 cursor-pointer">
          <input
            type="checkbox"
            checked={hoursForm.enabled}
            onChange={(e) => setHoursForm({ ...hoursForm, enabled: e.target.checked })}
            className="accent-[#25D366]"
          />
          <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.operatingHoursEnable}</span>
        </label>

        <div className="space-y-2">
          {WEEKDAYS.map((d) => {
            const day = hoursForm.days[d];
            return (
              <div key={d} className="flex items-center gap-3">
                <label className="flex items-center gap-2 cursor-pointer w-32 flex-shrink-0">
                  <input
                    type="checkbox"
                    checked={day.open}
                    disabled={!hoursForm.enabled}
                    onChange={(e) =>
                      setHoursForm({
                        ...hoursForm,
                        days: { ...hoursForm.days, [d]: { ...day, open: e.target.checked } },
                      })
                    }
                    className="accent-[#25D366]"
                  />
                  <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.weekdays[d]}</span>
                </label>
                {day.open ? (
                  <div className="flex items-center gap-2">
                    <input
                      type="time"
                      value={day.from}
                      disabled={!hoursForm.enabled}
                      onChange={(e) =>
                        setHoursForm({
                          ...hoursForm,
                          days: { ...hoursForm.days, [d]: { ...day, from: e.target.value } },
                        })
                      }
                      className="border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors disabled:opacity-50 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                    />
                    <span className="text-sm text-zinc-500 dark:text-zinc-400">–</span>
                    <input
                      type="time"
                      value={day.to}
                      disabled={!hoursForm.enabled}
                      onChange={(e) =>
                        setHoursForm({
                          ...hoursForm,
                          days: { ...hoursForm.days, [d]: { ...day, to: e.target.value } },
                        })
                      }
                      className="border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors disabled:opacity-50 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                    />
                  </div>
                ) : (
                  <span className="text-sm text-zinc-500 dark:text-zinc-400">{t.operatingHoursClosed}</span>
                )}
              </div>
            );
          })}
        </div>

        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.operatingHoursTimezone}
          </label>
          <input
            type="text"
            value={hoursForm.timezone}
            onChange={(e) => setHoursForm({ ...hoursForm, timezone: e.target.value })}
            className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
          <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.operatingHoursHelp}</p>
        </div>

        {hoursMessage && (
          <p
            className={`text-sm ${
              hoursMessage.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"
            }`}
          >
            {hoursMessage.text}
          </p>
        )}

        <button
          type="submit"
          disabled={hoursSaving}
          className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
        >
          {hoursSaving ? t.loading : t.operatingHoursSave}
        </button>
      </form>
      )}

      {tab === "automations" && hasFoodOrdering && automationSubTab === "orderCutoff" && (() => {
        // Order cutoff is the first automation driven by the generic, schema-based config form
        // (Phase 2): its panel is rendered from the catalog's configSchema, not bespoke JSX.
        const item = automationCatalog.find((a) => a.key === "order-cutoff");
        return item ? (
          <AutomationConfigForm botId={id} item={item} onSaved={fetchBot} />
        ) : null;
      })()}

      {tab === "automations" && automationSubTab === "vacationMode" && (() => {
        // Same generic, schema-driven config form. No capability gate: the backend serves this
        // automation to every bot, so gating the panel would strand the Configure button.
        const item = automationCatalog.find((a) => a.key === "vacation-mode");
        return item ? (
          <AutomationConfigForm botId={id} item={item} onSaved={fetchBot} />
        ) : null;
      })()}

      {tab === "automations" && automationSubTab === "ownerAlerts" && (() => {
        // Owner conversation alerts, same generic schema-driven form. Ungated like vacation
        // mode — the backend serves it to every bot, and it only ever fires for a bot whose
        // owner linked an admin phone.
        const item = automationCatalog.find((a) => a.key === "owner-activity-alerts");
        return item ? (
          <AutomationConfigForm botId={id} item={item} onSaved={fetchBot} />
        ) : null;
      })()}

      {tab === "automations" && hasFoodOrdering && automationSubTab === "batch" && (
      <form
        onSubmit={handleSaveBatch}
        className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6"
      >
        <div>
          <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{t.batchPreorderTitle}</h2>
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.batchPreorderDescription}</p>
        </div>

        {batchStatus && (
          <div className="bg-zinc-50 dark:bg-zinc-800/50 rounded-lg border border-zinc-200 dark:border-zinc-700 p-4">
            <div className="flex items-baseline justify-between mb-2">
              <span className="text-sm font-medium text-zinc-700 dark:text-zinc-200">{t.batchPreorderStatusTitle}</span>
              <span className="text-xs text-zinc-500 dark:text-zinc-400">{batchStatus.serviceDate}</span>
            </div>
            <div className="flex items-baseline gap-1 mb-2">
              <span className="text-2xl font-semibold text-zinc-900 dark:text-zinc-100">{batchStatus.totalRations}</span>
              <span className="text-sm text-zinc-500 dark:text-zinc-400">/ {batchStatus.minRations} {t.batchPreorderRationsWord}</span>
              <span className="ml-2 text-sm text-zinc-500 dark:text-zinc-400">· {batchStatus.pledgeCount} {t.batchPreorderPledgers}</span>
            </div>
            <div className="h-2 w-full rounded-full bg-zinc-200 dark:bg-zinc-700 overflow-hidden">
              <div
                className={`h-full rounded-full ${batchStatus.kitchenOpen ? "bg-[#25D366]" : "bg-amber-400"}`}
                style={{ width: `${Math.min(100, batchStatus.minRations > 0 ? Math.round((batchStatus.totalRations / batchStatus.minRations) * 100) : 0)}%` }}
              />
            </div>
            <p className="mt-2 text-sm">
              {batchStatus.kitchenOpen ? (
                <span className="text-green-700 dark:text-[#25D366] font-medium">{t.batchPreorderOpen}</span>
              ) : (
                <span className="text-amber-600 dark:text-amber-400">
                  {Math.max(0, batchStatus.minRations - batchStatus.totalRations)} {t.batchPreorderNeededSuffix}
                </span>
              )}
            </p>
            {batchStatus.settled && !batchStatus.decisionPending && (
              <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.batchPreorderSettledNote}</p>
            )}
            {batchStatus.decisionPending && (
              <div className="mt-3 rounded-lg border border-amber-300 dark:border-amber-700 bg-amber-50 dark:bg-amber-900/20 p-4">
                <p className="text-sm font-semibold text-amber-800 dark:text-amber-200 mb-1">
                  ⚠️ {t.batchDecisionTitle}
                  {batchStatus.decisionDate ? ` — ${batchStatus.decisionDate}` : ""}
                </p>
                <p className="text-xs text-amber-700 dark:text-amber-300 mb-3">{t.batchDecisionDescription}</p>
                <div className="flex gap-2">
                  <button
                    type="button"
                    disabled={batchDeciding}
                    onClick={() => handleBatchDecision(true)}
                    className="bg-[#25D366] text-[#052e16] text-sm font-medium px-3 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
                  >
                    {t.batchDecisionCook}
                  </button>
                  <button
                    type="button"
                    disabled={batchDeciding}
                    onClick={() => handleBatchDecision(false)}
                    className="bg-red-600 text-white text-sm font-medium px-3 py-2 rounded-lg hover:bg-red-700 transition-colors disabled:opacity-50"
                  >
                    {t.batchDecisionCancel}
                  </button>
                </div>
              </div>
            )}
            {batchDecisionMessage && (
              <p
                className={`mt-2 text-sm ${
                  batchDecisionMessage.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"
                }`}
              >
                {batchDecisionMessage.text}
              </p>
            )}
          </div>
        )}

        <label className="flex items-center gap-2 cursor-pointer">
          <input
            type="checkbox"
            checked={batchForm.enabled}
            onChange={(e) => setBatchForm({ ...batchForm, enabled: e.target.checked })}
            className="accent-[#25D366]"
          />
          <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.batchPreorderEnable}</span>
        </label>

        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.batchPreorderMinRations}
          </label>
          <input
            type="number"
            min={1}
            step={1}
            value={batchForm.minRations}
            onChange={(e) => setBatchForm({ ...batchForm, minRations: e.target.value })}
            className="w-24 border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
          />
          <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.batchPreorderMinRationsHelp}</p>
        </div>

        {batchMessage && (
          <p
            className={`text-sm ${
              batchMessage.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"
            }`}
          >
            {batchMessage.text}
          </p>
        )}

        <button
          type="submit"
          disabled={batchSaving}
          className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
        >
          {batchSaving ? t.loading : t.batchPreorderSave}
        </button>
      </form>
      )}

      {tab === "automations" && hasFoodOrdering && automationSubTab === "batch" && batchForm.enabled && (
      <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-4 mb-6">
        <div>
          <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{t.manualOrdersTitle}</h2>
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.manualOrdersDescription}</p>
        </div>

        {manualOrders.length > 0 ? (
          <ul className="divide-y divide-zinc-100 dark:divide-zinc-800 border border-zinc-100 dark:border-zinc-800 rounded-lg">
            {manualOrders.map((o) => (
              <li key={o.id} className="flex items-center justify-between px-3 py-2 text-sm">
                <span className="text-zinc-700 dark:text-zinc-200">
                  <span className="font-medium">{o.rations} {t.batchPreorderRationsWord}</span>
                  {o.note ? <span className="text-zinc-500 dark:text-zinc-400"> — {o.note}</span> : null}
                </span>
                <button
                  type="button"
                  onClick={() => handleDeleteManualOrder(o.id)}
                  className="text-red-600 dark:text-red-400 hover:text-red-700 dark:hover:text-red-400 text-xs font-medium"
                >
                  {t.manualOrderDelete}
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.manualOrdersEmpty}</p>
        )}

        <form onSubmit={handleAddManualOrder} className="flex flex-wrap items-end gap-3">
          <div>
            <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
              {t.manualOrderRations}
            </label>
            <input
              type="number"
              min={1}
              step={1}
              value={manualForm.rations}
              onChange={(e) => setManualForm({ ...manualForm, rations: e.target.value })}
              className="w-24 border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
            />
          </div>
          <div className="flex-1 min-w-[12rem]">
            <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
              {t.manualOrderNote}
            </label>
            <input
              type="text"
              value={manualForm.note}
              onChange={(e) => setManualForm({ ...manualForm, note: e.target.value })}
              placeholder={t.manualOrderNotePlaceholder}
              className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
            />
          </div>
          <button
            type="submit"
            disabled={manualSaving}
            className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
          >
            {manualSaving ? t.loading : t.manualOrderAdd}
          </button>
        </form>

        {manualMessage && (
          <p className={`text-sm ${manualMessage.kind === "ok" ? "text-green-700 dark:text-[#25D366]" : "text-red-600 dark:text-red-400"}`}>
            {manualMessage.text}
          </p>
        )}
      </div>
      )}

      {tab === "templates" && (
      <div className="space-y-6">
        <p className="text-sm text-zinc-500 dark:text-zinc-400">{tpl.intro}</p>

        <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6">
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.wabaLabel}</label>
          <div className="flex gap-2">
            <input
              value={wabaIdInput}
              onChange={(e) => { setWabaIdInput(e.target.value); setWabaSavedAt(false); }}
              placeholder={tpl.wabaPlaceholder}
              className="flex-1 border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
            />
            <button
              type="button"
              onClick={handleSaveWaba}
              disabled={wabaSaving}
              className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
            >
              {wabaSaving ? t.loading : wabaSavedAt ? tpl.saved : tpl.save}
            </button>
          </div>
          {wabaError && <p className="text-xs text-red-600 dark:text-red-400 mt-2">{wabaError}</p>}
          <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-2">{tpl.wabaHint}</p>
        </div>

        {!bot.whatsappBusinessAccountId ? (
          <div className="bg-amber-50 dark:bg-amber-900/20 border border-amber-200 dark:border-amber-800 text-amber-800 dark:text-amber-200 text-sm rounded-xl p-4">
            {tpl.wabaMissing}
          </div>
        ) : (
          <>
            <form onSubmit={handleCreateTemplate} className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-4">
              <h2 className="font-semibold">{editingTemplate ? tpl.editingHeading : tpl.createHeading}</h2>
              {editingTemplate && <p className="text-xs text-zinc-500 dark:text-zinc-400 -mt-2">{tpl.editHint}</p>}
              <div>
                <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.name}</label>
                <input
                  value={templateForm.name}
                  onChange={(e) => setTemplateForm((f) => ({ ...f, name: e.target.value }))}
                  placeholder={tpl.namePlaceholder}
                  required
                  disabled={!!editingTemplate}
                  className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm disabled:bg-zinc-100 dark:disabled:bg-zinc-800 disabled:text-zinc-500 dark:disabled:text-zinc-500 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                />
                <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">{tpl.nameHint}</p>
              </div>
              <div className="flex gap-3">
                <div className="flex-1">
                  <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.category}</label>
                  <select
                    value={templateForm.category}
                    onChange={(e) => setTemplateForm((f) => ({ ...f, category: e.target.value as (typeof TEMPLATE_CATEGORIES)[number] }))}
                    className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm bg-white dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                  >
                    {TEMPLATE_CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}
                  </select>
                </div>
                <div className="flex-1">
                  <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.language}</label>
                  <select
                    value={templateForm.language}
                    onChange={(e) => changeTemplateLanguage(e.target.value)}
                    disabled={!!editingTemplate}
                    className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm bg-white dark:bg-zinc-900 disabled:bg-zinc-100 dark:disabled:bg-zinc-800 disabled:text-zinc-500 dark:disabled:text-zinc-500 dark:text-zinc-100 dark:placeholder-zinc-500"
                  >
                    {TEMPLATE_LANGUAGES.map((l) => <option key={l} value={l}>{l}</option>)}
                  </select>
                </div>
              </div>
              {templateForm.category === "AUTHENTICATION" && !editingTemplate ? (
                <div className="space-y-3">
                  <p className="text-xs text-zinc-500 dark:text-zinc-400">{tpl.authIntro}</p>
                  <div>
                    <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.authExpiry}</label>
                    <input
                      type="number"
                      min={1}
                      max={90}
                      required
                      value={templateForm.codeExpirationMinutes}
                      onChange={(e) => setTemplateForm((f) => ({ ...f, codeExpirationMinutes: e.target.value }))}
                      className="w-32 border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100"
                    />
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.authButton}</label>
                    <input
                      value={templateForm.otpButtonText}
                      maxLength={25}
                      onChange={(e) => setTemplateForm((f) => ({ ...f, otpButtonText: e.target.value }))}
                      className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                    />
                    <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">{tpl.authButtonHint}</p>
                  </div>
                  <label className="flex items-center gap-2 text-sm text-zinc-700 dark:text-zinc-200">
                    <input
                      type="checkbox"
                      checked={templateForm.securityRecommendation}
                      onChange={(e) => setTemplateForm((f) => ({ ...f, securityRecommendation: e.target.checked }))}
                    />
                    {tpl.authSecurity}
                  </label>
                </div>
              ) : (
              <>
              <div>
                <div className="flex items-center justify-between mb-1">
                  <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200">{tpl.header}</label>
                  <div className="flex rounded-lg border border-zinc-200 dark:border-zinc-700 overflow-hidden text-xs">
                    {(["text", "image"] as const).map((kind) => (
                      <button
                        key={kind}
                        type="button"
                        onClick={() => setTemplateForm((f) => ({ ...f, headerType: kind }))}
                        className={`px-3 py-1 font-medium transition-colors ${
                          templateForm.headerType === kind
                            ? "bg-[#25D366] text-[#052e16]"
                            : "bg-white dark:bg-zinc-900 text-zinc-600 dark:text-zinc-300 hover:bg-zinc-50 dark:hover:bg-zinc-800"
                        }`}
                      >
                        {kind === "text" ? tpl.headerTypeText : tpl.headerTypeImage}
                      </button>
                    ))}
                  </div>
                </div>
                {templateForm.headerType === "text" ? (
                  <input
                    value={templateForm.headerText}
                    onChange={(e) => setTemplateForm((f) => ({ ...f, headerText: e.target.value }))}
                    className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                  />
                ) : (
                  <div className="space-y-2">
                    <input
                      key={templateFormEpoch}
                      type="file"
                      accept="image/jpeg,image/png"
                      onChange={(e) =>
                        setTemplateForm((f) => ({
                          ...f,
                          headerImageFile: e.target.files?.[0] ?? null,
                        }))
                      }
                      className="block w-full text-sm text-zinc-600 dark:text-zinc-300 file:mr-3 file:rounded-lg file:border-0 file:bg-zinc-100 dark:file:bg-zinc-800 file:px-3 file:py-2 file:text-sm file:font-medium file:text-zinc-700 dark:file:text-zinc-200 hover:file:bg-zinc-200 dark:hover:file:bg-zinc-700"
                    />
                    {headerImagePreview ? (
                      // eslint-disable-next-line @next/next/no-img-element
                      <img
                        src={headerImagePreview}
                        alt="Header preview"
                        className="max-h-40 rounded-lg border border-zinc-200 dark:border-zinc-700 object-cover"
                      />
                    ) : editingTemplate?.hasHeaderImage ? (
                      <div className="space-y-1">
                        {/* eslint-disable-next-line @next/next/no-img-element */}
                        <img
                          src={`/api/bots/${id}/templates/header-image?name=${encodeURIComponent(editingTemplate.name)}`}
                          alt="Current header"
                          className="max-h-40 rounded-lg border border-zinc-200 dark:border-zinc-700 object-cover"
                        />
                        <p className="text-xs text-zinc-500 dark:text-zinc-400">{tpl.headerImageCurrent}</p>
                      </div>
                    ) : null}
                    <p className="text-xs text-zinc-500 dark:text-zinc-400">{tpl.headerImageHint}</p>
                  </div>
                )}
              </div>
              <div>
                <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.body}</label>
                <textarea
                  value={templateForm.bodyText}
                  onChange={(e) => setTemplateForm((f) => ({ ...f, bodyText: e.target.value }))}
                  placeholder={tpl.bodyPlaceholder}
                  required
                  rows={3}
                  className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                />
                <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">{tpl.bodyHint}</p>
              </div>
              <div>
                <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.examples}</label>
                <input
                  value={templateForm.bodyExamples}
                  onChange={(e) => setTemplateForm((f) => ({ ...f, bodyExamples: e.target.value }))}
                  placeholder="Maria, ..."
                  className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                />
                <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">{tpl.examplesHint}</p>
              </div>
              <div>
                <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.footer}</label>
                <input
                  value={templateForm.footerText}
                  onChange={(e) => setTemplateForm((f) => ({ ...f, footerText: e.target.value }))}
                  className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                />
              </div>
              {/* Quick-reply buttons editor (max 3) */}
              <div>
                <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">{tpl.buttonsLabel}</label>
                <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">{tpl.buttonsHint}</p>
                {templateForm.quickReplyButtons.map((row, i) => (
                  <div key={i} className="flex flex-wrap items-center gap-2 mb-1.5">
                    {/* Action first — it determines the button's behaviour and seeds a default
                        label, which the operator can then edit freely. */}
                    <select
                      value={row.action}
                      onChange={(e) => patchTemplateButton(i, { action: e.target.value })}
                      className="border border-zinc-200 dark:border-zinc-700 rounded-lg px-2 py-2 text-sm bg-white dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                      title={tpl.actionLabel}
                    >
                      {BUTTON_ACTIONS.map((a) => (
                        <option key={a} value={a}>{tpl.actionNames[a]}</option>
                      ))}
                    </select>
                    {row.action === "PLEDGE" && (
                      <input
                        type="number"
                        min={1}
                        value={row.param ?? 1}
                        onChange={(e) =>
                          patchTemplateButton(i, { param: Math.max(1, Number(e.target.value) || 1) })
                        }
                        className="w-16 border border-zinc-200 dark:border-zinc-700 rounded-lg px-2 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                        title={tpl.actionPledgeQty}
                      />
                    )}
                    {/* Editable label — the text the customer sees on the button. Seeded from the
                        action's default but freely editable for every action. */}
                    <input
                      value={row.label}
                      onChange={(e) => patchTemplateButton(i, { label: e.target.value })}
                      maxLength={TEMPLATE_BUTTON_LABEL_MAX}
                      placeholder={tpl.buttonPlaceholder}
                      className="flex-1 min-w-[8rem] border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                    />
                    <button
                      type="button"
                      onClick={() => removeTemplateButton(i)}
                      className="text-zinc-500 dark:text-zinc-400 hover:text-red-600 dark:hover:text-red-400 px-1.5"
                      aria-label="Remove button"
                    >
                      ✕
                    </button>
                  </div>
                ))}
                {templateForm.quickReplyButtons.length < TEMPLATE_BUTTON_MAX && (
                  <div className="flex flex-wrap items-center gap-2 mt-1">
                    <button
                      type="button"
                      onClick={() => addTemplateButton("AI")}
                      className="text-xs font-medium text-green-700 dark:text-[#25D366] hover:underline"
                    >
                      {tpl.addButton}
                    </button>
                    <span className="text-xs text-zinc-300 dark:text-zinc-600">·</span>
                    <button
                      type="button"
                      onClick={() => addTemplateButton("OPT_OUT")}
                      className="text-xs px-2 py-0.5 rounded-full bg-zinc-100 dark:bg-zinc-800 text-zinc-600 dark:text-zinc-300 hover:bg-zinc-200 dark:hover:bg-zinc-700"
                    >
                      + {tpl.addUnsubChip}
                    </button>
                    <button
                      type="button"
                      onClick={() => addTemplateButton("ASK_QUANTITY")}
                      className="text-xs px-2 py-0.5 rounded-full bg-zinc-100 dark:bg-zinc-800 text-zinc-600 dark:text-zinc-300 hover:bg-zinc-200 dark:hover:bg-zinc-700"
                    >
                      + {tpl.addOtherAmountChip}
                    </button>
                  </div>
                )}
              </div>
              </>
              )}
              {templateMessage && (
                <p className={`text-sm ${templateMessage.kind === "ok" ? "text-green-700 dark:text-green-400" : "text-red-600 dark:text-red-400"}`}>
                  {templateMessage.text}
                </p>
              )}
              <div className="flex items-center gap-2">
                <button
                  type="submit"
                  disabled={templateCreating}
                  className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
                >
                  {editingTemplate
                    ? (templateCreating ? tpl.saving : tpl.saveChanges)
                    : (templateCreating ? tpl.creating : tpl.create)}
                </button>
                {editingTemplate && (
                  <button
                    type="button"
                    onClick={cancelEditTemplate}
                    disabled={templateCreating}
                    className="text-sm font-medium px-4 py-2 rounded-lg border border-zinc-200 dark:border-zinc-700 text-zinc-600 dark:text-zinc-300 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors disabled:opacity-50"
                  >
                    {tpl.cancelEdit}
                  </button>
                )}
              </div>
            </form>

            <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6">
              <div className="flex items-center justify-between mb-3">
                <h2 className="font-semibold">{tpl.listHeading}</h2>
                <button type="button" onClick={fetchTemplates} className="text-sm text-green-700 dark:text-[#25D366] hover:underline">
                  {tpl.refresh}
                </button>
              </div>
              {templatesLoading ? (
                <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.loading}</p>
              ) : templatesError ? (
                <p className="text-sm text-red-600 dark:text-red-400">{templatesError}</p>
              ) : templates.length === 0 ? (
                <p className="text-sm text-zinc-500 dark:text-zinc-400">{tpl.none}</p>
              ) : (
                <ul className="divide-y divide-zinc-100 dark:divide-zinc-800">
                  {templates.map((tm) => (
                    <li key={(tm.id || tm.name) + (tm.language || "")} className="py-2 flex items-center justify-between gap-3">
                      <div className="flex items-center gap-2 min-w-0">
                        {tm.headerFormat === "IMAGE" && tm.hasHeaderImage && (
                          // eslint-disable-next-line @next/next/no-img-element
                          <img
                            src={`/api/bots/${id}/templates/header-image?name=${encodeURIComponent(tm.name)}`}
                            alt=""
                            className="w-9 h-9 rounded-md border border-zinc-200 dark:border-zinc-700 object-cover shrink-0"
                          />
                        )}
                        <div className="min-w-0">
                          <p className="text-sm font-medium text-zinc-800 dark:text-zinc-200 truncate">
                            {tm.name}
                            {tm.headerFormat === "IMAGE" && (
                              <span className="ml-1.5 text-xs font-normal text-zinc-500 dark:text-zinc-400">🖼</span>
                            )}
                          </p>
                          <p className="text-xs text-zinc-500 dark:text-zinc-400">{[tm.category, tm.language].filter(Boolean).join(" · ")}</p>
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        <span className={`text-xs font-medium px-2 py-1 rounded-full ${
                          tm.status === "APPROVED" ? "bg-green-100 dark:bg-green-900/40 text-green-700 dark:text-green-300"
                            : tm.status === "REJECTED" ? "bg-red-100 dark:bg-red-900/30 text-red-700 dark:text-red-300"
                            : "bg-amber-100 dark:bg-amber-900/40 text-amber-700 dark:text-amber-300"
                        }`}>
                          {tm.status || "—"}
                        </span>
                        {EDITABLE_TEMPLATE_STATUSES.has(tm.status || "") && tm.id && (
                          <button
                            type="button"
                            onClick={() => startEditTemplate(tm)}
                            className="text-xs text-green-700 dark:text-[#25D366] hover:underline transition-colors"
                          >
                            {tpl.editLabel}
                          </button>
                        )}
                        <button
                          type="button"
                          onClick={() => handleDeleteTemplate(tm.name)}
                          className="text-xs text-zinc-500 dark:text-zinc-400 hover:text-red-600 dark:hover:text-red-400 transition-colors"
                        >
                          {tpl.deleteLabel}
                        </button>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </>
        )}
      </div>
      )}

      {tab === "danger" && (
      <div className="bg-white dark:bg-zinc-900 rounded-xl border border-red-200 dark:border-red-800 p-6">
        <h2 className="font-semibold text-red-600 dark:text-red-400 mb-2">{t.dangerZone}</h2>
        <p className="text-sm text-zinc-500 dark:text-zinc-400 mb-4">
          {t.dangerZoneDesc}
        </p>
        <button
          onClick={handleDelete}
          disabled={deleting}
          className="bg-red-600 text-white text-sm font-medium px-4 py-2 rounded-lg hover:bg-red-700 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-600 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950 disabled:opacity-50"
        >
          {deleting ? t.deleting : t.deleteBot}
        </button>
        {deleteError && (
          <p className="text-sm text-red-600 dark:text-red-400 mt-3">{t.actionFailed}</p>
        )}
      </div>
      )}
    </div>
  );
}
