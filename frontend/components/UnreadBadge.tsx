"use client";

import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

/** What the assistant has posted on its owner thread since the owner last looked. */
export default function UnreadBadge({ count }: { count?: number }) {
  const { lang } = useLanguage();
  if (!count) return null;
  return (
    <span className="ml-2 inline-block min-w-5 rounded-full bg-[#25D366] px-1.5 text-center align-middle text-xs font-semibold leading-5 text-[#052e16]">
      {count}
      <span className="sr-only"> {translations[lang].ownerThreadUnread}</span>
    </span>
  );
}
