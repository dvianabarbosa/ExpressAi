"use client";

import { useEffect, useState, use } from "react";
import Link from "next/link";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

type Status = "SENT" | "DELIVERED" | "READ" | "FAILED";

interface RecipientRow {
  conversationId: string;
  label: string;
  status: Status;
  failureReason: string | null;
}

interface Report {
  broadcastId: string;
  templateName: string;
  language: string;
  createdAt: string;
  total: number;
  sent: number;
  delivered: number;
  read: number;
  failed: number;
  recipients: RecipientRow[];
}

export default function AnnouncementReportPage({
  params,
}: {
  params: Promise<{ id: string; broadcastId: string }>;
}) {
  const { id, broadcastId } = use(params);
  const { lang } = useLanguage();
  const t = translations[lang];
  const [report, setReport] = useState<Report | null>(null);
  const [loading, setLoading] = useState(true);

  // Poll while anything is still in-flight (not all READ/FAILED) so webhook-driven
  // delivered/read updates surface without a manual refresh.
  useEffect(() => {
    let cancelled = false;
    let handle: ReturnType<typeof setTimeout> | null = null;

    const load = async () => {
      try {
        const res = await fetch(`/api/bots/${id}/announcements/${broadcastId}`);
        if (res.ok) {
          const data: Report = await res.json();
          if (!cancelled) {
            setReport(data);
            const settled = data.recipients.every(
              (r) => r.status === "READ" || r.status === "FAILED",
            );
            if (!settled) handle = setTimeout(load, 5000);
          }
        }
      } catch {
        // network blip — stop polling; user can refresh
      } finally {
        if (!cancelled) setLoading(false);
      }
    };
    load();
    return () => {
      cancelled = true;
      if (handle) clearTimeout(handle);
    };
  }, [id, broadcastId]);

  return (
    <div>
      <Link
        href={`/bots/${id}/announcements`}
        className="text-xs text-zinc-500 dark:text-zinc-400 hover:underline"
      >
        {t.announcementBack}
      </Link>

      {loading && !report ? (
        <p className="text-sm text-zinc-500 dark:text-zinc-400 mt-4">{t.loading}</p>
      ) : !report ? (
        <p className="text-sm text-red-500 mt-4">{t.somethingWentWrong}</p>
      ) : (
        <>
          <div className="flex items-center justify-between gap-3 mt-2 mb-4">
            <div>
              <h1 className="text-xl md:text-2xl font-bold">{report.templateName}</h1>
              <p className="text-xs text-zinc-400 dark:text-zinc-500">
                {new Date(report.createdAt).toLocaleString()} · {report.language}
              </p>
            </div>
          </div>

          <div className="flex flex-wrap gap-2 mb-5 text-xs">
            <Stat label={t.announcementTotal} value={report.total} color="zinc" />
            <Stat label={t.announcementStatusSENT} value={report.sent} color="zinc" />
            <Stat label={t.announcementStatusDELIVERED} value={report.delivered} color="emerald" />
            <Stat label={t.announcementStatusREAD} value={report.read} color="blue" />
            <Stat label={t.announcementStatusFAILED} value={report.failed} color="red" />
          </div>

          <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 overflow-hidden">
            <div className="grid grid-cols-[1fr_auto] gap-2 px-4 py-2 border-b border-zinc-100 dark:border-zinc-800 text-xs font-semibold uppercase tracking-wide text-zinc-400 dark:text-zinc-500">
              <span>{t.announcementColContact}</span>
              <span>{t.announcementColStatus}</span>
            </div>
            {report.recipients.map((r) => (
              <div
                key={r.conversationId}
                className="grid grid-cols-[1fr_auto] gap-2 items-center px-4 py-2.5 border-b border-zinc-50 dark:border-zinc-800 last:border-0"
              >
                <div className="min-w-0">
                  <p className="text-sm truncate">{r.label}</p>
                  {r.status === "FAILED" && r.failureReason && (
                    <p className="text-xs text-red-500 dark:text-red-400 truncate">{r.failureReason}</p>
                  )}
                </div>
                <StatusBadge status={r.status} t={t} />
              </div>
            ))}
          </div>
        </>
      )}
    </div>
  );
}

function Stat({
  label,
  value,
  color,
}: {
  label: string;
  value: number;
  color: "zinc" | "blue" | "emerald" | "red";
}) {
  const cls = {
    zinc: "bg-zinc-100 text-zinc-700 dark:bg-zinc-800 dark:text-zinc-300",
    blue: "bg-sky-100 text-sky-700 dark:bg-sky-900/40 dark:text-sky-300",
    emerald: "bg-emerald-100 text-emerald-700 dark:bg-emerald-900/40 dark:text-emerald-300",
    red: "bg-red-100 text-red-700 dark:bg-red-900/30 dark:text-red-300",
  }[color];
  return (
    <span className={`px-3 py-1.5 rounded-lg font-medium ${cls}`}>
      {label}: {value}
    </span>
  );
}

function StatusBadge({
  status,
  t,
}: {
  status: Status;
  t: (typeof translations)[keyof typeof translations];
}) {
  const map: Record<Status, { label: string; cls: string }> = {
    SENT: { label: t.announcementStatusSENT, cls: "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-400" },
    DELIVERED: { label: t.announcementStatusDELIVERED, cls: "bg-emerald-100 text-emerald-700 dark:bg-emerald-900/40 dark:text-emerald-300" },
    READ: { label: t.announcementStatusREAD, cls: "bg-sky-100 text-sky-700 dark:bg-sky-900/40 dark:text-sky-300" },
    FAILED: { label: t.announcementStatusFAILED, cls: "bg-red-100 text-red-700 dark:bg-red-900/30 dark:text-red-300" },
  };
  const { label, cls } = map[status];
  return <span className={`text-xs font-medium px-2.5 py-1 rounded-full ${cls}`}>{label}</span>;
}
