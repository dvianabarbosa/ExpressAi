import { CONTACT_EMAIL, CONTACT_FALLBACK } from "@/lib/operator-info";
import type { Lang } from "@/lib/locale-routes";

/** The operator's contact email as a mailto link, or a neutral phrase while none is configured. */
export default function ContactEmail({ lang, subject }: { lang: Lang; subject?: string }) {
  if (!CONTACT_EMAIL) return <>{CONTACT_FALLBACK[lang]}</>;
  const href = `mailto:${CONTACT_EMAIL}${subject ? `?subject=${encodeURIComponent(subject)}` : ""}`;
  return (
    <a href={href} className="text-[#25D366] underline">
      {CONTACT_EMAIL}
    </a>
  );
}
