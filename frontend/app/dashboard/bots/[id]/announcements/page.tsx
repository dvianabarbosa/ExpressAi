"use client";

import { useEffect, useState, use } from "react";
import Link from "next/link";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

interface CampaignSummary {
  broadcastId: string;
  templateName: string;
  language: string;
  createdAt: string;
  total: number;
  sent: number;
  delivered: number;
  read: number;
  failed: number;
}

// Show this many rows at first; "Load more" reveals another page at a time so the list stays short
// even as campaigns accumulate.
const PAGE_SIZE = 10;

export default function AnnouncementsPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const { lang } = useLanguage();
  const t = translations[lang];
  const [campaigns, setCampaigns] = useState<CampaignSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [visible, setVisible] = useState(PAGE_SIZE);
  const [deleting, setDeleting] = useState<string | null>(null);

  useEffect(() => {
    fetch(`/api/bots/${id}/announcements`)
      .then((r) => (r.ok ? r.json() : []))
      .then((list) => { if (Array.isArray(list)) setCampaigns(list); })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [id]);

  async function remove(broadcastId: string) {
    if (deleting) return;
    if (!window.confirm(t.announcementDeleteConfirm)) return;
    setDeleting(broadcastId);
    try {
      const res = await fetch(`/api/bots/${id}/announcements/${broadcastId}`, { method: "DELETE" });
      if (!res.ok) {
        window.alert(t.announcementDeleteFailed);
        return;
      }
      setCampaigns((prev) => prev.filter((c) => c.broadcastId !== broadcastId));
    } catch {
      window.alert(t.announcementDeleteFailed);
    } finally {
      setDeleting(null);
    }
  }

  return (
    <div>
      <div className="flex items-center justify-between mb-6 gap-3">
        <h1 className="text-xl md:text-2xl font-bold">{t.announcementReportsTitle}</h1>
        <Link
          href={`/bots/${id}/conversations`}
          className="text-xs font-medium px-3 py-1.5 rounded-lg border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
        >
          {t.conversations}
        </Link>
      </div>

      {loading ? (
        <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.loading}</p>
      ) : campaigns.length === 0 ? (
        <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.announcementNoCampaigns}</p>
      ) : (
        <>
          <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 overflow-hidden divide-y divide-zinc-50 dark:divide-zinc-800">
            {campaigns.slice(0, visible).map((c) => (
              <div
                key={c.broadcastId}
                className="flex items-center gap-2 p-4 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
              >
                <Link
                  href={`/bots/${id}/announcements/${c.broadcastId}`}
                  className="flex-1 min-w-0 flex items-center justify-between gap-3"
                >
                  <div className="min-w-0">
                    <p className="text-sm font-medium truncate">{c.templateName}</p>
                    <p className="text-xs text-zinc-400 dark:text-zinc-500">
                      {new Date(c.createdAt).toLocaleString()} · {c.language}
                    </p>
                  </div>
                  <div className="flex items-center gap-2 text-xs whitespace-nowrap">
                    <Pill color="zinc" label={`${t.announcementTotal} ${c.total}`} />
                    <Pill color="blue" label={`${t.announcementStatusREAD} ${c.read}`} />
                    <Pill color="emerald" label={`${t.announcementStatusDELIVERED} ${c.delivered}`} />
                    {c.failed > 0 && <Pill color="red" label={`${t.announcementStatusFAILED} ${c.failed}`} />}
                  </div>
                </Link>
                <button
                  type="button"
                  onClick={() => remove(c.broadcastId)}
                  disabled={deleting === c.broadcastId}
                  title={t.announcementDelete}
                  aria-label={t.announcementDelete}
                  className="shrink-0 text-zinc-300 dark:text-zinc-600 hover:text-red-500 dark:hover:text-red-500 transition-colors text-lg leading-none px-2 disabled:opacity-40"
                >
                  {deleting === c.broadcastId ? "…" : "🗑"}
                </button>
              </div>
            ))}
          </div>
          {visible < campaigns.length && (
            <div className="mt-4 text-center">
              <button
                type="button"
                onClick={() => setVisible((v) => v + PAGE_SIZE)}
                className="text-sm font-medium px-4 py-2 rounded-lg border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors"
              >
                {t.announcementLoadMore} ({campaigns.length - visible})
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}

function Pill({ color, label }: { color: "zinc" | "blue" | "emerald" | "red"; label: string }) {
  const cls = {
    zinc: "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-400",
    blue: "bg-sky-100 text-sky-700 dark:bg-sky-900/40 dark:text-sky-300",
    emerald: "bg-emerald-100 text-emerald-700 dark:bg-emerald-900/40 dark:text-emerald-300",
    red: "bg-red-100 text-red-700 dark:bg-red-900/30 dark:text-red-300",
  }[color];
  return <span className={`px-2 py-0.5 rounded-full font-medium ${cls}`}>{label}</span>;
}
