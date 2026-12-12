"use client";

import { useEffect, useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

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

// Static payload the backend recognises as a marketing opt-out when the customer taps the
// unsubscribe button (see MarketingOptOutKeywords.OPT_OUT_BUTTON_PAYLOAD on the backend).
const MARKETING_OPT_OUT_PAYLOAD = "MARKETING_OPT_OUT";

interface RecipientOption {
  id: string;
  label: string;
  optedOut: boolean;
  /** The owner's own (unlinked) admin thread: listed in the panel, never a recipient. The
   *  backend refuses it too; here it is simply not selectable. */
  ownerThread?: boolean;
}

interface Props {
  botId: string;
  recipients: RecipientOption[];
  onClose: () => void;
  onSent: (sent: number, total: number) => void;
}

// A modal to compose a templated announcement: pick an approved template, fill its variables,
// choose which contacts receive it, and send. The backend records the send as a campaign whose
// per-recipient read status is shown on the announcement report page.
export default function AnnouncementComposer({ botId, recipients, onClose, onSent }: Props) {
  const { lang } = useLanguage();
  const t = translations[lang];

  const [templates, setTemplates] = useState<TemplateOption[]>([]);

  // Escape closes the modal from anywhere inside it.
  useEffect(() => {
    const onKey = (e: globalThis.KeyboardEvent) => {
      if (e.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);
  const [templateName, setTemplateName] = useState("");
  const [headerParams, setHeaderParams] = useState<string[]>([]);
  const [bodyParams, setBodyParams] = useState<string[]>([]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    fetch(`/api/bots/${botId}/templates`)
      .then((r) => (r.ok ? r.json() : []))
      .then((list: TemplateOption[]) => {
        if (Array.isArray(list)) {
          setTemplates(list.filter((tpl) => tpl.status === "APPROVED"));
        }
      })
      .catch(() => {});
  }, [botId]);

  const selectedTemplate = templates.find((tpl) => tpl.name === templateName) ?? null;

  function toggle(id: string) {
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

  async function send() {
    if (sending || !selectedTemplate || selected.size === 0) return;
    setSending(true);
    setError("");
    try {
      // If the template has an unsubscribe button, attach the opt-out payload to it (by index) so a
      // tap is recorded as a marketing opt-out. Blank entries leave other buttons untouched.
      const quickReplyPayloads =
        selectedTemplate.unsubscribeButtonIndex >= 0
          ? selectedTemplate.quickReplyButtons.map((_, i) =>
              i === selectedTemplate.unsubscribeButtonIndex ? MARKETING_OPT_OUT_PAYLOAD : "",
            )
          : [];

      const res = await fetch(`/api/bots/${botId}/announcements`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          templateName: selectedTemplate.name,
          language: selectedTemplate.language,
          headerParams: headerParams.map((p) => p.trim()),
          bodyParams: bodyParams.map((p) => p.trim()),
          quickReplyPayloads,
          recipientConversationIds: [...selected],
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        setError(data?.error || t.somethingWentWrong);
        return;
      }
      onSent(data.sent ?? 0, data.totalRecipients ?? selected.size);
      onClose();
    } finally {
      setSending(false);
    }
  }

  // Meta rejects blank parameters too, so every declared variable must be filled.
  const allVarsFilled =
    headerParams.every((p) => p.trim().length > 0) &&
    bodyParams.every((p) => p.trim().length > 0);
  const canSend = !!selectedTemplate && selected.size > 0 && allVarsFilled && !sending;

  // Live preview: substitute each {{n}} with the value typed into the matching variable field, so
  // the operator sees the final message as the recipient will. While a field is still empty we leave
  // its {{n}} placeholder in place so it stays clear where that variable goes. Header and body each
  // number their variables from {{1}}, so each substitutes against its own params array.
  const substitute = (text: string | null, params: string[]) =>
    (text ?? "").replace(/\{\{\s*(\d+)\s*\}\}/g, (match, n) => {
      const value = params[Number(n) - 1];
      return value && value.trim().length > 0 ? value : match;
    });
  const headerPreview = substitute(selectedTemplate?.headerText ?? null, headerParams);
  const bodyPreview = substitute(selectedTemplate?.bodyText ?? null, bodyParams);

  return (
    <div
      className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4"
      onClick={onClose}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label={t.announcementComposeTitle}
        className="bg-white dark:bg-zinc-900 rounded-2xl w-full max-w-lg max-h-[90vh] overflow-y-auto p-6"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between mb-4">
          <h2 className="text-lg font-bold">{t.announcementComposeTitle}</h2>
          <button
            type="button"
            onClick={onClose}
            className="text-zinc-500 hover:text-zinc-700 dark:text-zinc-400 dark:hover:text-zinc-200 text-xl leading-none rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
            aria-label={t.close}
          >
            ✕
          </button>
        </div>

        {/* Template */}
        <label className="block text-sm font-medium mb-1">{t.announcementTemplate}</label>
        <select
          value={templateName}
          onChange={(e) => {
            const name = e.target.value;
            setTemplateName(name);
            const tpl = templates.find((x) => x.name === name);
            // Render exactly as many inputs as the template declares — no more, no fewer — so we
            // never send a parameter the template doesn't accept (Meta error 132018).
            setHeaderParams(Array(tpl?.headerParamCount ?? 0).fill(""));
            setBodyParams(Array(tpl?.bodyParamCount ?? 0).fill(""));
          }}
          className="w-full rounded-lg border border-zinc-200 dark:border-zinc-700 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500 px-3 py-2 text-sm mb-1 outline-none focus:ring-2 focus:ring-[#25D366]"
        >
          <option value="">{t.announcementSelectTemplate}</option>
          {templates.map((tpl) => (
            <option key={tpl.id} value={tpl.name}>
              {tpl.name} · {tpl.category} ({tpl.language})
            </option>
          ))}
        </select>
        <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-3">{t.announcementOnlyApproved}</p>

        {/* Category — drives Meta's per-user marketing frequency cap, so surface it up front */}
        {selectedTemplate && <CategoryNote category={selectedTemplate.category} t={t} />}

        {/* Unsubscribe-button status, relevant for MARKETING sends */}
        {selectedTemplate?.category?.toUpperCase() === "MARKETING" && (
          <p
            className={`text-xs mb-4 ${
              selectedTemplate.unsubscribeButtonIndex >= 0
                ? "text-green-700 dark:text-green-400"
                : "text-amber-700 dark:text-amber-400"
            }`}
          >
            {selectedTemplate.unsubscribeButtonIndex >= 0
              ? `✓ ${t.announcementHasUnsubButton}`
              : `⚠ ${t.announcementNoUnsubButton}`}
          </p>
        )}

        {/* Header + body preview — variables substituted live as the operator fills them in below.
            Image-header templates show their fixed banner image (streamed through the backend). */}
        {(selectedTemplate?.headerText || selectedTemplate?.bodyText ||
          selectedTemplate?.headerFormat === "IMAGE") && (
          <div className="bg-zinc-50 dark:bg-zinc-800/50 border border-zinc-100 dark:border-zinc-800 rounded-lg px-3 py-2 mb-4">
            {selectedTemplate?.headerFormat === "IMAGE" && selectedTemplate?.hasHeaderImage && (
              // eslint-disable-next-line @next/next/no-img-element
              <img
                src={`/api/bots/${botId}/templates/header-image?name=${encodeURIComponent(selectedTemplate.name)}`}
                alt=""
                className="w-full max-h-40 rounded-md object-cover mb-2"
              />
            )}
            {selectedTemplate?.headerText && (
              <p className="text-xs font-semibold text-zinc-700 dark:text-zinc-200 whitespace-pre-wrap">{headerPreview}</p>
            )}
            {selectedTemplate?.bodyText && (
              <p className="text-xs text-zinc-500 dark:text-zinc-400 whitespace-pre-wrap">{bodyPreview}</p>
            )}
          </div>
        )}

        {/* Variables — exactly the count the template declares */}
        {selectedTemplate && (headerParams.length > 0 || bodyParams.length > 0) && (
          <div className="mb-4 space-y-3">
            <VarGroup
              title={t.announcementHeaderVars}
              params={headerParams}
              onChange={(i, v) => setParam(headerParams, setHeaderParams, i, v)}
              placeholder={t.announcementVarPlaceholder}
            />
            <VarGroup
              title={t.announcementBodyVars}
              params={bodyParams}
              onChange={(i, v) => setParam(bodyParams, setBodyParams, i, v)}
              placeholder={t.announcementVarPlaceholder}
            />
          </div>
        )}

        {/* Recipients */}
        <div className="flex items-center justify-between mb-1">
          <label className="text-sm font-medium">{t.announcementRecipients}</label>
          <div className="flex gap-2 text-xs">
            <button
              type="button"
              onClick={() => setSelected(new Set(recipients.filter((r) => !r.optedOut && !r.ownerThread).map((r) => r.id)))}
              className="text-green-700 dark:text-[#25D366] hover:underline rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]"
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
        </div>
        <div className="border border-zinc-200 dark:border-zinc-700 rounded-lg max-h-48 overflow-y-auto divide-y divide-zinc-50 dark:divide-zinc-800">
          {recipients.length === 0 ? (
            <p className="p-3 text-sm text-zinc-500 dark:text-zinc-400">{t.announcementNoContacts}</p>
          ) : (
            recipients.map((r) =>
              r.ownerThread ? (
                <div
                  key={r.id}
                  className="flex items-center justify-between gap-2 px-3 py-2 text-sm text-zinc-500 dark:text-zinc-400"
                >
                  <span className="truncate">{r.label}</span>
                  <span className="text-xs font-medium bg-zinc-200 dark:bg-zinc-800 text-zinc-600 dark:text-zinc-400 px-2 py-0.5 rounded-full whitespace-nowrap">
                    {t.ownerThreadUnlinked}
                  </span>
                </div>
              ) : r.optedOut ? (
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
                <label key={r.id} className="flex items-center gap-2 px-3 py-2 text-sm cursor-pointer hover:bg-zinc-50 dark:hover:bg-zinc-800">
                  <input
                    type="checkbox"
                    checked={selected.has(r.id)}
                    onChange={() => toggle(r.id)}
                    className="accent-[#25D366]"
                  />
                  <span className="truncate">{r.label}</span>
                </label>
              ),
            )
          )}
        </div>

        {error && <p className="text-xs text-red-600 dark:text-red-400 mt-2">{error}</p>}

        <div className="flex items-center justify-between mt-5">
          <span className="text-xs text-zinc-500 dark:text-zinc-400">
            {t.announcementSelectedCount.replace("{n}", String(selected.size))}
          </span>
          <button
            type="button"
            onClick={send}
            disabled={!canSend}
            className="bg-[#25D366] text-[#052e16] text-sm font-medium px-5 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50"
          >
            {sending ? t.announcementSending : t.announcementSend}
          </button>
        </div>
      </div>
    </div>
  );
}

// Shows the template's category and what it means for Meta's per-user marketing frequency cap.
// MARKETING is capped (send sparingly); UTILITY/AUTHENTICATION are transactional and uncapped.
function CategoryNote({
  category,
  t,
}: {
  category: string;
  t: (typeof translations)[keyof typeof translations];
}) {
  const isMarketing = category?.toUpperCase() === "MARKETING";
  const style = isMarketing
    ? "bg-amber-50 border-amber-200 text-amber-800 dark:bg-amber-900/20 dark:border-amber-800 dark:text-amber-200"
    : "bg-green-50 border-green-200 text-green-800 dark:bg-green-900/30 dark:border-green-800 dark:text-green-200";
  const note = isMarketing ? t.announcementCategoryMarketing : t.announcementCategoryUtility;
  return (
    <div className={`text-xs border rounded-lg px-3 py-2 mb-4 ${style}`}>
      <span className="font-semibold uppercase tracking-wide">{category}</span>
      {note && <span className="ml-1">— {note}</span>}
    </div>
  );
}

function VarGroup({
  title,
  params,
  onChange,
  placeholder,
}: {
  title: string;
  params: string[];
  onChange: (i: number, v: string) => void;
  placeholder: string;
}) {
  if (params.length === 0) return null;
  return (
    <div>
      <span className="text-xs font-medium text-zinc-600 dark:text-zinc-300">{title}</span>
      {params.map((p, i) => (
        <div key={i} className="mt-1">
          <input
            type="text"
            value={p}
            onChange={(e) => onChange(i, e.target.value)}
            placeholder={placeholder.replace("{n}", String(i + 1))}
            className="w-full rounded-lg border border-zinc-200 dark:border-zinc-700 dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500 px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366]"
          />
        </div>
      ))}
    </div>
  );
}
