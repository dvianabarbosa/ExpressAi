"use client";

import { useCallback, useEffect, useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

type Version = { id: string; body: string; source: "OWNER" | "MANAGER" | "RESTORE"; createdAt: string };

/**
 * Every text the instructions had before, whoever changed it. Restoring is immediate: the owner is
 * pressing the button themselves. It sits inside the settings form, so no button here submits it.
 *
 * @param current the instructions now saved; a new value means there may be a new version
 */
export default function InstructionVersions({
  botId,
  current,
  onRestored,
}: {
  botId: string;
  current: string;
  onRestored: (personality: string) => void;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const [open, setOpen] = useState(false);
  const [versions, setVersions] = useState<Version[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  const [restored, setRestored] = useState(false);
  const base = `/api/bots/${botId}/instruction-versions`;

  const load = useCallback(() => {
    fetch(base)
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then((data: { versions: Version[] }) => {
        setVersions(data.versions);
        setFailed(false);
      })
      .catch(() => setFailed(true));
  }, [base]);

  useEffect(() => {
    if (open) load();
  }, [open, load, current]);

  async function restore(version: Version) {
    if (!window.confirm(t.versionsRestoreConfirm)) return;
    setBusy(true);
    setFailed(false);
    setRestored(false);
    const res = await fetch(`${base}/${version.id}/restore`, { method: "POST" }).catch(() => null);
    const data = res?.ok ? await res.json().catch(() => null) : null;
    setBusy(false);
    if (typeof data?.personality !== "string") {
      setFailed(true);
      return;
    }
    setRestored(true);
    onRestored(data.personality);
    load();
  }

  const by = { OWNER: t.versionsByOwner, MANAGER: t.versionsByManager, RESTORE: t.versionsByRestore };
  const locale = lang === "en" ? "en-GB" : lang === "va" ? "ca-ES" : "es-ES";

  return (
    <details className="mt-2" onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary className="inline-block cursor-pointer rounded py-1 text-sm font-medium text-green-700 hover:underline dark:text-[#25D366] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]">
        {t.versionsTitle}
      </summary>
      <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.versionsIntro}</p>
      {failed && (
        <p role="alert" className="mt-2 text-sm text-red-600 dark:text-red-400">{t.versionsError}</p>
      )}
      {restored && <p role="status" className="mt-2 text-sm text-green-700 dark:text-[#25D366]">{t.versionsRestored}</p>}
      {versions?.length === 0 && (
        <p className="mt-2 text-sm text-zinc-500 dark:text-zinc-400">{t.versionsEmpty}</p>
      )}
      <ul className="mt-2 max-h-96 space-y-2 overflow-y-auto">
        {versions?.map((version) => (
          <li key={version.id} className="rounded-lg bg-zinc-50 px-3 py-2 dark:bg-zinc-800/50">
            <div className="flex items-start gap-3">
              <div className="min-w-0 flex-1">
                <p className="text-sm font-medium">
                  {new Date(version.createdAt).toLocaleString(locale, { dateStyle: "medium", timeStyle: "short" })}
                </p>
                <p className="text-xs text-zinc-500 dark:text-zinc-400">{by[version.source]}</p>
              </div>
              <button
                type="button"
                onClick={() => restore(version)}
                disabled={busy}
                className="shrink-0 rounded-lg border border-zinc-200 px-3 py-2 text-sm font-medium transition-colors hover:bg-zinc-100 dark:border-zinc-700 dark:hover:bg-zinc-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50"
              >
                {t.versionsRestore}
              </button>
            </div>
            <p className="mt-2 max-h-40 overflow-y-auto whitespace-pre-wrap break-words text-sm text-zinc-600 dark:text-zinc-300">
              {version.body}
            </p>
          </li>
        ))}
      </ul>
    </details>
  );
}
