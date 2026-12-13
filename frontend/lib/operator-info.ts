// Who runs this instance, for the legal pages and landing contact points. Every value comes from
// configuration and is baked into the bundle at build time (NEXT_PUBLIC_*): unset means the
// page says "the operator of this instance" or leaves the contact point out, never another
// operator's name or address. These are public by nature; secrets never go in NEXT_PUBLIC_*.
import type { Lang } from "@/lib/locale-routes";

export const OPERATOR_NAME = (process.env.NEXT_PUBLIC_OPERATOR_NAME ?? "").trim();
export const CONTACT_EMAIL = (process.env.NEXT_PUBLIC_CONTACT_EMAIL ?? "").trim();
export const CONTACT_PHONE = (process.env.NEXT_PUBLIC_CONTACT_PHONE ?? "").trim();
/** Digits only (wa.me form), e.g. "34600000000". Empty hides every WhatsApp entry point. */
export const CONTACT_WHATSAPP = (process.env.NEXT_PUBLIC_CONTACT_WHATSAPP ?? "").replace(/\D/g, "");

/** The public upstream repository of ExpressAi. */
export const UPSTREAM_SOURCE_URL = "https://github.com/dvianabarbosa/ExpressAi";
/**
 * Where the source code this instance runs is published (AGPL-3.0 §13). An operator running a
 * modified copy points it at their fork; unset means the upstream repository.
 */
export const SOURCE_URL = (process.env.NEXT_PUBLIC_SOURCE_URL ?? "").trim() || UPSTREAM_SOURCE_URL;

const OPERATOR_FALLBACK: Record<Lang, string> = {
  en: "the operator of this instance",
  es: "el operador de esta instancia",
  va: "l'operador d'aquesta instància",
};

export const CONTACT_FALLBACK: Record<Lang, string> = {
  en: "the contact address published by the operator",
  es: "la dirección de contacto que publica el operador",
  va: "l'adreça de contacte que publica l'operador",
};

/** The configured operator name, or a neutral phrase in the page's language. */
export function operatorName(lang: Lang): string {
  return OPERATOR_NAME || OPERATOR_FALLBACK[lang];
}

/** Text after a contact email: ` or <phone>.` when a phone is configured, else `.` */
export function contactPhoneTail(lang: Lang): string {
  if (!CONTACT_PHONE) return ".";
  const or = { en: "or", es: "o llama al", va: "o telefona al" }[lang];
  return ` ${or} ${CONTACT_PHONE}.`;
}
