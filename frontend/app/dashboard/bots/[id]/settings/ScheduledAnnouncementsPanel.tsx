"use client";

import { useCallback, useEffect, useState } from "react";
import { useLanguage, pick, type Lang } from "@/lib/language-context";
import { translations } from "@/lib/translations";

// Static payload the backend recognises as a marketing opt-out when the customer taps the
// unsubscribe button (same convention as the manual AnnouncementComposer).
const MARKETING_OPT_OUT_PAYLOAD = "MARKETING_OPT_OUT";

const DAY_ORDER = [
  "MONDAY",
  "TUESDAY",
  "WEDNESDAY",
  "THURSDAY",
  "FRIDAY",
  "SATURDAY",
  "SUNDAY",
] as const;
type Day = (typeof DAY_ORDER)[number];

const DAY_LABELS: Record<Lang, Record<Day, string>> = {
  en: {
    MONDAY: "Mon",
    TUESDAY: "Tue",
    WEDNESDAY: "Wed",
    THURSDAY: "Thu",
    FRIDAY: "Fri",
    SATURDAY: "Sat",
    SUNDAY: "Sun",
  },
  es: {
    MONDAY: "Lun",
    TUESDAY: "Mar",
    WEDNESDAY: "Mié",
    THURSDAY: "Jue",
    FRIDAY: "Vie",
    SATURDAY: "Sáb",
    SUNDAY: "Dom",
  },
  // The standard Valencian/Catalan weekday abbreviations. Three-letter forms are ambiguous
  // (dilluns/dimarts/dimecres/dijous/divendres all start "di"), so the two-letter ones are used.
  va: {
    MONDAY: "Dl",
    TUESDAY: "Dt",
    WEDNESDAY: "Dc",
    THURSDAY: "Dj",
    FRIDAY: "Dv",
    SATURDAY: "Ds",
    SUNDAY: "Dg",
  },
};

interface TemplateOption {
  id: string;
  name: string;
  status: string;
  category: string;
  language: string;
  headerParamCount: number;
  bodyParamCount: number;
  headerText: string | null;
  bodyText: string | null;
  quickReplyButtons: string[];
  unsubscribeButtonIndex: number;
  headerFormat?: string | null;
  hasHeaderImage?: boolean;
}

interface ScheduleItem {
  id: string;
  name: string;
  templateName: string;
  language: string;
  headerParams: string[];
  bodyParams: string[];
  quickReplyPayloads: string[];
  recipientConversationIds: string[];
  sendDays: string[];
  sendHour: number;
  sendMinute: number;
  timezone: string;
  enabled: boolean;
  lastSentDate: string | null;
  createdAt: string;
}

interface ConversationSummary {
  id: string;
  whatsappJid: string;
  displayPhone: string | null;
  marketingOptOut: boolean;
}

interface RecipientOption {
  id: string;
  label: string;
  optedOut: boolean;
}

function recipientLabel(c: ConversationSummary): string {
  if (c.displayPhone && c.displayPhone.trim().length > 0) return c.displayPhone;
  return c.whatsappJid.split("@")[0];
}

function two(n: number): string {
  return String(n).padStart(2, "0");
}

// The Scheduled announcements panel: lists a bot's recurring announcements and edits one — the
// template (with its variable values), the audience, and the local days-of-week + time each blast
// goes out. The backend scheduler dispatches due schedules through the same campaign path as a
// manual announcement, so runs show up on the announcement reports page.
export default function ScheduledAnnouncementsPanel({ botId }: { botId: string }) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const dayLabels = pick(DAY_LABELS, lang);

  const [schedules, setSchedules] = useState<ScheduleItem[]>([]);
  const [templates, setTemplates] = useState<TemplateOption[]>([]);
  const [recipients, setRecipients] = useState<RecipientOption[]>([]);
  const [loading, setLoading] = useState(true);
  // null = list view; "new" = creating; otherwise the id of the schedule being edited.
  const [editing, setEditing] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");

  const [name, setName] = useState("");
  const [templateName, setTemplateName] = useState("");
  const [headerParams, setHeaderParams] = useState<string[]>([]);
  const [bodyParams, setBodyParams] = useState<string[]>([]);
  const [days, setDays] = useState<Set<Day>>(new Set());
  const [time, setTime] = useState("10:00");
  const [timezone, setTimezone] = useState("Europe/Madrid");
  const [enabled, setEnabled] = useState(true);
  const [allContacts, setAllContacts] = useState(true);
  const [selected, setSelected] = useState<Set<string>>(new Set());

  const fetchSchedules = useCallback(async () => {
    const res = await fetch(`/api/bots/${botId}/announcement-schedules`);
    if (res.ok) {
      const list = await res.json();
      if (Array.isArray(list)) setSchedules(list);
    }
    setLoading(false);
  }, [botId]);

  useEffect(() => {
    fetchSchedules();
    fetch(`/api/bots/${botId}/templates`)
      .then((r) => (r.ok ? r.json() : []))
      .then((list: TemplateOption[]) => {
        if (Array.isArray(list)) {
          setTemplates(list.filter((tpl) => tpl.status === "APPROVED"));
        }
      })
      .catch(() => {});
    fetch(`/api/bots/${botId}/conversations`)
      .then((r) => (r.ok ? r.json() : []))
      .then((list: ConversationSummary[]) => {
        if (Array.isArray(list)) {
          setRecipients(
            list.map((c) => ({
              id: c.id,
              label: recipientLabel(c),
              optedOut: Boolean(c.marketingOptOut),
            })),
          );
        }
      })
      .catch(() => {});
  }, [botId, fetchSchedules]);

  const selectedTemplate = templates.find((tpl) => tpl.name === templateName) ?? null;

  function startNew() {
    setEditing("new");
    setError("");
    setName("");
    setTemplateName("");
    setHeaderParams([]);
    setBodyParams([]);
    setDays(new Set());
    setTime("10:00");
    setTimezone("Europe/Madrid");
    setEnabled(true);
    setAllContacts(true);
    setSelected(new Set());
  }

  function startEdit(s: ScheduleItem) {
    setEditing(s.id);
    setError("");
    setName(s.name);
    setTemplateName(s.templateName);
    setHeaderParams(s.headerParams);
    setBodyParams(s.bodyParams);
    setDays(new Set(s.sendDays.filter((d): d is Day => (DAY_ORDER as readonly string[]).includes(d))));
    setTime(`${two(s.sendHour)}:${two(s.sendMinute)}`);
    setTimezone(s.timezone);
    setEnabled(s.enabled);
    setAllContacts(s.recipientConversationIds.length === 0);
    setSelected(new Set(s.recipientConversationIds));
  }

  function pickTemplate(nextName: string) {
    setTemplateName(nextName);
    const tpl = templates.find((x) => x.name === nextName);
    // Render exactly as many inputs as the template declares — no more, no fewer — so we never
    // send a parameter the template doesn't accept (Meta error 132018).
    setHeaderParams(Array(tpl?.headerParamCount ?? 0).fill(""));
    setBodyParams(Array(tpl?.bodyParamCount ?? 0).fill(""));
  }

  function toggleDay(day: Day) {
    setDays((prev) => {
      const next = new Set(prev);
      if (next.has(day)) next.delete(day);
      else next.add(day);
      return next;
    });
  }

  function toggleRecipient(id: string) {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  function setParam(list: string[], setList: (v: string[]) => void, i: number, value: string) {
    const next = [...list];
    next[i] = value;
    setList(next);
  }

  const allVarsFilled =
    headerParams.every((p) => p.trim().length > 0) &&
    bodyParams.every((p) => p.trim().length > 0);
  const [hourStr, minuteStr] = time.split(":");
  const canSave =
    !!selectedTemplate &&
    name.trim().length > 0 &&
    days.size > 0 &&
    allVarsFilled &&
    timezone.trim().length > 0 &&
    hourStr !== undefined &&
    minuteStr !== undefined &&
    (allContacts || selected.size > 0) &&
    !saving;

  async function save() {
    if (!canSave || !selectedTemplate) return;
    setSaving(true);
    setError("");
    try {
      // If the template has an unsubscribe button, attach the opt-out payload to it (by index) so
      // a tap is recorded as a marketing opt-out. Blank entries leave other buttons untouched.
      const quickReplyPayloads =
        selectedTemplate.unsubscribeButtonIndex >= 0
          ? selectedTemplate.quickReplyButtons.map((_, i) =>
              i === selectedTemplate.unsubscribeButtonIndex ? MARKETING_OPT_OUT_PAYLOAD : "",
            )
          : [];
      const body = JSON.stringify({
        name: name.trim(),
        templateName: selectedTemplate.name,
        language: selectedTemplate.language,
        headerParams: headerParams.map((p) => p.trim()),
        bodyParams: bodyParams.map((p) => p.trim()),
        quickReplyPayloads,
        recipientConversationIds: allContacts ? [] : [...selected],
        sendDays: DAY_ORDER.filter((d) => days.has(d)),
        sendHour: Number(hourStr),
        sendMinute: Number(minuteStr),
        timezone: timezone.trim(),
        enabled,
      });
      const res = await fetch(
        editing === "new"
          ? `/api/bots/${botId}/announcement-schedules`
          : `/api/bots/${botId}/announcement-schedules/${editing}`,
        {
          method: editing === "new" ? "POST" : "PUT",
          headers: { "Content-Type": "application/json" },
          body,
        },
      );
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        setError(data?.error || t.schedAnnSaveError);
        return;
      }
      setEditing(null);
      await fetchSchedules();
    } catch {
      setError(t.schedAnnSaveError);
    } finally {
      setSaving(false);
    }
  }

  async function remove(s: ScheduleItem) {
    if (!window.confirm(t.schedAnnDeleteConfirm)) return;
    const res = await fetch(`/api/bots/${botId}/announcement-schedules/${s.id}`, {
      method: "DELETE",
    });
    if (!res.ok) {
      window.alert(t.schedAnnDeleteError);
      return;
    }
    setSchedules((prev) => prev.filter((x) => x.id !== s.id));
  }

  // Live preview: substitute each {{n}} with the value typed into the matching variable field.
  const substitute = (text: string | null, params: string[]) =>
    (text ?? "").replace(/\{\{\s*(\d+)\s*\}\}/g, (match, n) => {
      const value = params[Number(n) - 1];
      return value && value.trim().length > 0 ? value : match;
    });
  const headerPreview = substitute(selectedTemplate?.headerText ?? null, headerParams);
  const bodyPreview = substitute(selectedTemplate?.bodyText ?? null, bodyParams);

  const inputCls =
    "w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500";

  if (editing === null) {
    return (
      <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6">
        <div>
          <h2 className="font-semibold text-zinc-900 dark:text-zinc-100 mb-1">{t.schedAnnTitle}</h2>
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.schedAnnDescription}</p>
        </div>

        {loading ? (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.schedAnnLoading}</p>
        ) : schedules.length === 0 ? (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.schedAnnListEmpty}</p>
        ) : (
          <div className="border border-zinc-100 dark:border-zinc-800 rounded-lg divide-y divide-zinc-50 dark:divide-zinc-800">
            {schedules.map((s) => (
              <div key={s.id} className="flex items-center gap-3 p-3">
                <div className="flex-1 min-w-0">
                  <p className="text-sm font-medium truncate">
                    {s.name}
                    <span className="ml-2 text-xs font-normal text-zinc-500 dark:text-zinc-400">
                      {s.templateName}
                    </span>
                  </p>
                  <p className="text-xs text-zinc-500 dark:text-zinc-400">
                    {DAY_ORDER.filter((d) => s.sendDays.includes(d))
                      .map((d) => dayLabels[d])
                      .join(", ")}{" "}
                    · {two(s.sendHour)}:{two(s.sendMinute)} ({s.timezone}) ·{" "}
                    {s.recipientConversationIds.length === 0
                      ? t.schedAnnAudienceAll
                      : `${s.recipientConversationIds.length} ${t.announcementRecipients.toLowerCase()}`}
                  </p>
                  <p className="text-xs text-zinc-500 dark:text-zinc-400">
                    {t.schedAnnLastSent}: {s.lastSentDate ?? t.schedAnnNeverSent}
                  </p>
                </div>
                <span
                  className={`shrink-0 text-xs px-2 py-0.5 rounded-full ${
                    s.enabled
                      ? "bg-green-100 dark:bg-green-900/40 text-green-700 dark:text-green-300"
                      : "bg-zinc-100 dark:bg-zinc-800 text-zinc-500 dark:text-zinc-400"
                  }`}
                >
                  {s.enabled ? t.schedAnnEnabled : t.schedAnnPaused}
                </span>
                <button
                  type="button"
                  onClick={() => startEdit(s)}
                  className="shrink-0 text-sm font-medium text-green-700 dark:text-[#25D366] hover:underline"
                >
                  {t.surveyEditAction}
                </button>
                <button
                  type="button"
                  onClick={() => remove(s)}
                  className="shrink-0 text-sm font-medium text-red-500 hover:underline"
                >
                  {t.surveyDeleteAction}
                </button>
              </div>
            ))}
          </div>
        )}

        <button
          type="button"
          onClick={startNew}
          className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors"
        >
          {t.schedAnnNew}
        </button>
      </div>
    );
  }

  return (
    <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-5 mb-6">
      <button
        type="button"
        onClick={() => setEditing(null)}
        className="text-sm font-medium text-zinc-500 dark:text-zinc-400 hover:text-zinc-800 dark:hover:text-zinc-200"
      >
        {t.schedAnnBack}
      </button>

      {/* Name */}
      <div>
        <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
          {t.schedAnnName}
        </label>
        <input
          type="text"
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder={t.schedAnnNamePlaceholder}
          className={inputCls}
        />
      </div>

      {/* Template */}
      <div>
        <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
          {t.announcementTemplate}
        </label>
        <select value={templateName} onChange={(e) => pickTemplate(e.target.value)} className={inputCls}>
          <option value="">{t.announcementSelectTemplate}</option>
          {templates.map((tpl) => (
            <option key={tpl.id} value={tpl.name}>
              {tpl.name} · {tpl.category} ({tpl.language})
            </option>
          ))}
        </select>
        <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">{t.announcementOnlyApproved}</p>
      </div>

      {/* Unsubscribe-button status, relevant for MARKETING sends */}
      {selectedTemplate?.category?.toUpperCase() === "MARKETING" && (
        <p
          className={`text-xs ${
            selectedTemplate.unsubscribeButtonIndex >= 0 ? "text-green-700 dark:text-green-400" : "text-amber-700 dark:text-amber-400"
          }`}
        >
          {selectedTemplate.unsubscribeButtonIndex >= 0
            ? `✓ ${t.announcementHasUnsubButton}`
            : `⚠ ${t.announcementNoUnsubButton}`}
        </p>
      )}

      {/* Header + body preview — variables substituted live; image-header templates show their
          fixed banner image (streamed through the backend). */}
      {(selectedTemplate?.headerText || selectedTemplate?.bodyText ||
        selectedTemplate?.headerFormat === "IMAGE") && (
        <div className="bg-zinc-50 dark:bg-zinc-800/50 border border-zinc-100 dark:border-zinc-800 rounded-lg px-3 py-2">
          {selectedTemplate?.headerFormat === "IMAGE" && selectedTemplate?.hasHeaderImage && (
            // eslint-disable-next-line @next/next/no-img-element
            <img
              src={`/api/bots/${botId}/templates/header-image?name=${encodeURIComponent(selectedTemplate.name)}`}
              alt=""
              className="w-full max-h-40 rounded-md object-cover mb-2"
            />
          )}
          {selectedTemplate?.headerText && (
            <p className="text-xs font-semibold text-zinc-700 dark:text-zinc-200 whitespace-pre-wrap">
              {headerPreview}
            </p>
          )}
          {selectedTemplate?.bodyText && (
            <p className="text-xs text-zinc-500 dark:text-zinc-400 whitespace-pre-wrap">{bodyPreview}</p>
          )}
        </div>
      )}

      {/* Variables — exactly the count the template declares */}
      {selectedTemplate && (headerParams.length > 0 || bodyParams.length > 0) && (
        <div className="space-y-3">
          {headerParams.length > 0 && (
            <div>
              <span className="text-xs font-medium text-zinc-600 dark:text-zinc-300">
                {t.announcementHeaderVars}
              </span>
              {headerParams.map((p, i) => (
                <input
                  key={i}
                  type="text"
                  value={p}
                  onChange={(e) => setParam(headerParams, setHeaderParams, i, e.target.value)}
                  placeholder={t.announcementVarPlaceholder.replace("{n}", String(i + 1))}
                  className={`${inputCls} mt-1`}
                />
              ))}
            </div>
          )}
          {bodyParams.length > 0 && (
            <div>
              <span className="text-xs font-medium text-zinc-600 dark:text-zinc-300">
                {t.announcementBodyVars}
              </span>
              {bodyParams.map((p, i) => (
                <input
                  key={i}
                  type="text"
                  value={p}
                  onChange={(e) => setParam(bodyParams, setBodyParams, i, e.target.value)}
                  placeholder={t.announcementVarPlaceholder.replace("{n}", String(i + 1))}
                  className={`${inputCls} mt-1`}
                />
              ))}
            </div>
          )}
        </div>
      )}

      {/* Days of the week */}
      <div>
        <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
          {t.schedAnnDays}
        </label>
        <div className="flex flex-wrap gap-2">
          {DAY_ORDER.map((day) => {
            const active = days.has(day);
            return (
              <button
                key={day}
                type="button"
                onClick={() => toggleDay(day)}
                className={`px-3 py-1.5 text-sm font-medium rounded-full border transition-colors ${
                  active
                    ? "border-[#25D366] bg-[#25D366] text-[#052e16]"
                    : "border-zinc-200 dark:border-zinc-700 text-zinc-600 dark:text-zinc-300 hover:border-zinc-300 dark:hover:border-zinc-600"
                }`}
              >
                {dayLabels[day]}
              </button>
            );
          })}
        </div>
        {days.size === 0 && (
          <p className="mt-1 text-xs text-amber-700">{t.schedAnnDayError}</p>
        )}
      </div>

      {/* Time + timezone */}
      <div className="flex gap-3">
        <div>
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.schedAnnTime}
          </label>
          <input
            type="time"
            value={time}
            onChange={(e) => setTime(e.target.value)}
            className={`${inputCls} w-32`}
          />
        </div>
        <div className="flex-1">
          <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.schedAnnTimezone}
          </label>
          <input
            type="text"
            value={timezone}
            onChange={(e) => setTimezone(e.target.value)}
            placeholder="Europe/Madrid"
            className={inputCls}
          />
        </div>
      </div>

      {/* Audience */}
      <div>
        <label className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
          {t.announcementRecipients}
        </label>
        <label className="flex items-center gap-2 cursor-pointer text-sm text-zinc-700 dark:text-zinc-200">
          <input
            type="radio"
            checked={allContacts}
            onChange={() => setAllContacts(true)}
            className="accent-[#25D366]"
          />
          {t.schedAnnAudienceAll}
        </label>
        <label className="flex items-center gap-2 cursor-pointer text-sm text-zinc-700 dark:text-zinc-200 mt-1">
          <input
            type="radio"
            checked={!allContacts}
            onChange={() => setAllContacts(false)}
            className="accent-[#25D366]"
          />
          {t.schedAnnAudienceSelected}
        </label>
        {!allContacts && (
          <>
            <div className="flex justify-end gap-2 text-xs mt-2 mb-1">
              <button
                type="button"
                onClick={() =>
                  setSelected(new Set(recipients.filter((r) => !r.optedOut).map((r) => r.id)))
                }
                className="text-green-700 hover:underline"
              >
                {t.announcementSelectAll}
              </button>
              <button
                type="button"
                onClick={() => setSelected(new Set())}
                className="text-zinc-500 dark:text-zinc-400 hover:underline"
              >
                {t.announcementClearSelection}
              </button>
            </div>
            <div className="border border-zinc-200 dark:border-zinc-700 rounded-lg max-h-48 overflow-y-auto divide-y divide-zinc-50 dark:divide-zinc-800">
              {recipients.length === 0 ? (
                <p className="p-3 text-sm text-zinc-500 dark:text-zinc-400">{t.announcementNoContacts}</p>
              ) : (
                recipients.map((r) =>
                  r.optedOut ? (
                    <div
                      key={r.id}
                      className="flex items-center justify-between gap-2 px-3 py-2 text-sm text-zinc-500 dark:text-zinc-400"
                      title={t.marketingOptOutHint}
                    >
                      <span className="truncate line-through">{r.label}</span>
                      <span className="text-xs font-semibold uppercase tracking-wide bg-zinc-200 dark:bg-zinc-700 text-zinc-600 dark:text-zinc-300 px-2 py-0.5 rounded-full whitespace-nowrap">
                        {t.marketingOptedOut}
                      </span>
                    </div>
                  ) : (
                    <label
                      key={r.id}
                      className="flex items-center gap-2 px-3 py-2 text-sm cursor-pointer hover:bg-zinc-50 dark:hover:bg-zinc-800"
                    >
                      <input
                        type="checkbox"
                        checked={selected.has(r.id)}
                        onChange={() => toggleRecipient(r.id)}
                        className="accent-[#25D366]"
                      />
                      <span className="truncate">{r.label}</span>
                    </label>
                  ),
                )
              )}
            </div>
            <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">
              {t.announcementSelectedCount.replace("{n}", String(selected.size))}
            </p>
          </>
        )}
      </div>

      {/* Enabled */}
      <label className="flex items-center gap-2 cursor-pointer">
        <input
          type="checkbox"
          checked={enabled}
          onChange={(e) => setEnabled(e.target.checked)}
          className="accent-[#25D366]"
        />
        <span className="text-sm text-zinc-700 dark:text-zinc-200">{t.schedAnnEnabled}</span>
      </label>

      {error && <p className="text-xs text-red-600 dark:text-red-400 dark:text-red-400">{error}</p>}

      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={save}
          disabled={!canSave}
          className="bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
        >
          {saving ? t.schedAnnSaving : t.schedAnnSave}
        </button>
        <button
          type="button"
          onClick={() => setEditing(null)}
          className="text-sm font-medium text-zinc-500 dark:text-zinc-400 hover:text-zinc-800 dark:hover:text-zinc-200"
        >
          {t.cancel}
        </button>
      </div>
    </div>
  );
}
