"use client";

import { useCallback, useEffect, useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

// Wire names must match the backend WebhookEventType enum.
const EVENT_ORDER = [
  "customer.created",
  "customer.updated",
  "order.created",
  "order.paid",
  "order.cancelled",
  "message.received",
] as const;
type EventName = (typeof EVENT_ORDER)[number];
// message.received carries customer text, so a new endpoint must opt in to it explicitly.
const DEFAULT_EVENTS = EVENT_ORDER.filter((e) => e !== "message.received");

interface EndpointItem {
  id: string;
  url: string;
  events: string[];
  enabled: boolean;
  consecutiveFailures: number;
  lastSuccessAt?: string;
  lastFailureAt?: string;
  lastError?: string;
  autoDisabledAt?: string;
  createdAt: string;
  secret?: string;
}

interface DeliveryItem {
  id: string;
  eventType: string;
  status: string;
  attemptCount: number;
  lastResponseCode?: number;
  lastError?: string;
  createdAt: string;
  deliveredAt?: string;
}

interface ApiKeyItem {
  id: string;
  name: string;
  keyPrefix: string;
  last4: string;
  createdAt: string;
  lastUsedAt?: string;
  revokedAt?: string;
  key?: string;
}

const cardClass =
  "bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 mb-6";
const inputClass =
  "w-full rounded-lg border border-zinc-200 dark:border-zinc-700 bg-white dark:bg-zinc-800 px-3 py-2 text-sm text-zinc-900 dark:text-zinc-100 focus:outline-none focus:ring-2 focus:ring-[#25D366]/40";
const primaryBtnClass =
  "text-sm bg-[#25D366] text-[#052e16] font-medium px-3 py-1.5 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50";
const subtleBtnClass =
  "text-sm text-zinc-600 hover:text-zinc-900 dark:text-zinc-400 dark:hover:text-zinc-100 font-medium";
const dangerBtnClass =
  "text-sm text-red-600 hover:text-red-700 dark:text-red-400 dark:hover:text-red-300 font-medium";
const secretBoxClass =
  "mt-2 rounded-lg border border-amber-200 bg-amber-50 dark:border-amber-900/50 dark:bg-amber-900/10 p-3 text-xs";

function CopyButton({ value, t }: { value: string; t: { copyAction: string; copiedAction: string } }) {
  const [copied, setCopied] = useState(false);
  return (
    <button
      type="button"
      className="ml-2 shrink-0 text-xs font-medium text-[#128C4A] dark:text-[#25D366] hover:underline"
      onClick={() => {
        navigator.clipboard.writeText(value).then(() => {
          setCopied(true);
          setTimeout(() => setCopied(false), 2000);
        });
      }}
    >
      {copied ? t.copiedAction : t.copyAction}
    </button>
  );
}

// Webhooks + API-keys management for the bot settings Integrations tab. Only rendered when the
// bot holds the INTEGRATIONS capability; all data comes from the backend via the proxy routes
// (no Prisma dev-fallback — secrets and the delivery outbox only exist backend-side).
export default function IntegrationsApiPanel({ botId }: { botId: string }) {
  const { lang } = useLanguage();
  const t = translations[lang];

  const eventLabels: Record<EventName, string> = {
    "customer.created": t.eventCustomerCreated,
    "customer.updated": t.eventCustomerUpdated,
    "order.created": t.eventOrderCreated,
    "order.paid": t.eventOrderPaid,
    "order.cancelled": t.eventOrderCancelled,
    "message.received": t.eventMessageReceived,
  };

  const [endpoints, setEndpoints] = useState<EndpointItem[]>([]);
  const [keys, setKeys] = useState<ApiKeyItem[]>([]);
  // Endpoint form: null = closed, "new" = creating, otherwise the endpoint id being edited.
  const [editing, setEditing] = useState<string | null>(null);
  const [formUrl, setFormUrl] = useState("");
  const [formEvents, setFormEvents] = useState<Set<EventName>>(new Set(DEFAULT_EVENTS));
  const [formEnabled, setFormEnabled] = useState(true);
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  // One-time reveals, keyed by endpoint/key id.
  const [revealedSecrets, setRevealedSecrets] = useState<Record<string, string>>({});
  const [revealedKeys, setRevealedKeys] = useState<Record<string, string>>({});
  const [deliveriesFor, setDeliveriesFor] = useState<string | null>(null);
  const [deliveries, setDeliveries] = useState<DeliveryItem[]>([]);
  const [testQueuedFor, setTestQueuedFor] = useState<string | null>(null);
  const [keyName, setKeyName] = useState("");
  const [creatingKey, setCreatingKey] = useState(false);
  const [keyFormOpen, setKeyFormOpen] = useState(false);

  const refresh = useCallback(() => {
    fetch(`/api/bots/${botId}/webhook-endpoints`)
      .then((r) => (r.ok ? r.json() : []))
      .then((list: EndpointItem[]) => {
        if (Array.isArray(list)) setEndpoints(list);
      })
      .catch(() => {});
    fetch(`/api/bots/${botId}/api-keys`)
      .then((r) => (r.ok ? r.json() : []))
      .then((list: ApiKeyItem[]) => {
        if (Array.isArray(list)) setKeys(list);
      })
      .catch(() => {});
  }, [botId]);

  useEffect(() => {
    refresh();
  }, [refresh]);

  function startNew() {
    setEditing("new");
    setFormUrl("");
    setFormEvents(new Set(DEFAULT_EVENTS));
    setFormEnabled(true);
    setFormError("");
  }

  function startEdit(endpoint: EndpointItem) {
    setEditing(endpoint.id);
    setFormUrl(endpoint.url);
    setFormEvents(
      new Set(endpoint.events.filter((e): e is EventName => (EVENT_ORDER as readonly string[]).includes(e))),
    );
    setFormEnabled(endpoint.enabled);
    setFormError("");
  }

  async function submitEndpoint() {
    if (!formUrl.trim() || formEvents.size === 0) return;
    setSaving(true);
    setFormError("");
    const body = { url: formUrl.trim(), events: [...formEvents], enabled: formEnabled };
    const res = editing === "new"
      ? await fetch(`/api/bots/${botId}/webhook-endpoints`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
      : await fetch(`/api/bots/${botId}/webhook-endpoints/${editing}`, {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        });
    setSaving(false);
    if (!res.ok) {
      setFormError(t.webhookSaveError);
      return;
    }
    const saved: EndpointItem = await res.json();
    if (saved.secret) {
      setRevealedSecrets((prev) => ({ ...prev, [saved.id]: saved.secret! }));
    }
    setEditing(null);
    await refresh();
  }

  async function deleteEndpoint(endpointId: string) {
    if (!confirm(t.webhookDeleteConfirm)) return;
    const res = await fetch(`/api/bots/${botId}/webhook-endpoints/${endpointId}`, {
      method: "DELETE",
    });
    if (res.ok) await refresh();
  }

  async function rotateSecret(endpointId: string) {
    if (!confirm(t.webhookRotateConfirm)) return;
    const res = await fetch(
      `/api/bots/${botId}/webhook-endpoints/${endpointId}/rotate-secret`,
      { method: "POST" },
    );
    if (res.ok) {
      const { secret } = await res.json();
      setRevealedSecrets((prev) => ({ ...prev, [endpointId]: secret }));
    }
  }

  async function sendTest(endpointId: string) {
    const res = await fetch(`/api/bots/${botId}/webhook-endpoints/${endpointId}/test`, {
      method: "POST",
    });
    if (res.ok || res.status === 202) {
      setTestQueuedFor(endpointId);
      setTimeout(() => setTestQueuedFor(null), 4000);
    }
  }

  async function toggleDeliveries(endpointId: string) {
    if (deliveriesFor === endpointId) {
      setDeliveriesFor(null);
      return;
    }
    const res = await fetch(
      `/api/bots/${botId}/webhook-endpoints/${endpointId}/deliveries`,
    );
    if (res.ok) {
      const list = await res.json();
      if (Array.isArray(list)) {
        setDeliveries(list);
        setDeliveriesFor(endpointId);
      }
    }
  }

  async function createKey() {
    if (!keyName.trim()) return;
    setCreatingKey(true);
    const res = await fetch(`/api/bots/${botId}/api-keys`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name: keyName.trim() }),
    });
    setCreatingKey(false);
    if (!res.ok) return;
    const created: ApiKeyItem = await res.json();
    if (created.key) {
      setRevealedKeys((prev) => ({ ...prev, [created.id]: created.key! }));
    }
    setKeyName("");
    setKeyFormOpen(false);
    await refresh();
  }

  async function revokeKey(keyId: string) {
    if (!confirm(t.apiKeyRevokeConfirm)) return;
    const res = await fetch(`/api/bots/${botId}/api-keys/${keyId}`, { method: "DELETE" });
    if (res.ok) await refresh();
  }

  const endpointForm = (
    <div className="mt-3 space-y-3">
      <input
        type="url"
        className={inputClass}
        placeholder={t.webhookUrlLabel}
        value={formUrl}
        onChange={(e) => setFormUrl(e.target.value)}
      />
      <div>
        <div className="text-xs font-medium text-zinc-500 dark:text-zinc-400 mb-1.5">
          {t.webhookEventsLabel}
        </div>
        <div className="flex flex-wrap gap-x-4 gap-y-1.5">
          {EVENT_ORDER.map((event) => (
            <label key={event} className="flex items-center gap-1.5 text-sm">
              <input
                type="checkbox"
                className="accent-[#25D366]"
                checked={formEvents.has(event)}
                onChange={(e) => {
                  const next = new Set(formEvents);
                  if (e.target.checked) next.add(event);
                  else next.delete(event);
                  setFormEvents(next);
                }}
              />
              {eventLabels[event]}
            </label>
          ))}
        </div>
      </div>
      {editing !== "new" && (
        <label className="flex items-center gap-1.5 text-sm">
          <input
            type="checkbox"
            className="accent-[#25D366]"
            checked={formEnabled}
            onChange={(e) => setFormEnabled(e.target.checked)}
          />
          {t.webhookEnabledLabel}
        </label>
      )}
      {formError && <p className="text-sm text-red-600 dark:text-red-400">{formError}</p>}
      <div className="flex gap-3">
        <button
          type="button"
          className={primaryBtnClass}
          disabled={saving || !formUrl.trim() || formEvents.size === 0}
          onClick={submitEndpoint}
        >
          {t.save}
        </button>
        <button type="button" className={subtleBtnClass} onClick={() => setEditing(null)}>
          {t.cancel}
        </button>
      </div>
    </div>
  );

  return (
    <>
      {/* Webhooks */}
      <div className={cardClass}>
        <div className="flex items-center justify-between gap-3 mb-1">
          <h2 className="font-semibold">{t.webhooksTitle}</h2>
          {editing === null && (
            <button type="button" className={primaryBtnClass} onClick={startNew}>
              {t.webhookAddEndpoint}
            </button>
          )}
        </div>
        <p className="text-sm text-zinc-500 dark:text-zinc-400 mb-4">{t.webhooksIntro}</p>

        {editing === "new" && endpointForm}

        {endpoints.length === 0 && editing === null && (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.webhookNoEndpoints}</p>
        )}

        <div className="space-y-3 mt-3">
          {endpoints.map((endpoint) => (
            <div
              key={endpoint.id}
              className="rounded-xl border border-zinc-200/80 dark:border-zinc-800 bg-zinc-50 dark:bg-zinc-800/40 px-4 py-3"
            >
              <div className="flex items-center justify-between gap-3">
                <div className="min-w-0">
                  <div className="text-sm font-medium text-zinc-900 dark:text-zinc-100 truncate">
                    {endpoint.url}
                  </div>
                  <div className="mt-1 flex flex-wrap items-center gap-1.5">
                    <span
                      className={`inline-block rounded-full px-2 py-0.5 text-xs font-medium ${
                        endpoint.enabled
                          ? "bg-green-100 text-green-700 dark:bg-green-900/40 dark:text-green-300"
                          : "bg-zinc-100 text-zinc-500 dark:bg-zinc-800 dark:text-zinc-400"
                      }`}
                    >
                      {endpoint.enabled ? t.integrationConnected : t.integrationNotConnected}
                    </span>
                    {endpoint.events.map((event) => (
                      <span
                        key={event}
                        className="inline-block rounded-full bg-zinc-100 dark:bg-zinc-800 px-2 py-0.5 text-xs text-zinc-500 dark:text-zinc-400"
                      >
                        {event}
                      </span>
                    ))}
                  </div>
                </div>
                <div className="flex shrink-0 items-center gap-3">
                  <button type="button" className={subtleBtnClass} onClick={() => startEdit(endpoint)}>
                    {t.editAction}
                  </button>
                  <button type="button" className={dangerBtnClass} onClick={() => deleteEndpoint(endpoint.id)}>
                    {t.deleteAction}
                  </button>
                </div>
              </div>

              {endpoint.autoDisabledAt && (
                <p className="mt-2 text-xs text-amber-700 dark:text-amber-400">
                  {t.webhookAutoDisabled}
                  {endpoint.lastError ? ` (${endpoint.lastError})` : ""}
                </p>
              )}

              {revealedSecrets[endpoint.id] && (
                <div className={secretBoxClass}>
                  <span className="font-medium">{t.webhookSecretShownOnce}</span>
                  <div className="mt-1 flex items-center">
                    <code className="break-all">{revealedSecrets[endpoint.id]}</code>
                    <CopyButton value={revealedSecrets[endpoint.id]} t={t} />
                  </div>
                </div>
              )}

              {editing === endpoint.id && endpointForm}

              <div className="mt-2 flex flex-wrap items-center gap-4 text-xs">
                <button type="button" className={subtleBtnClass} onClick={() => sendTest(endpoint.id)}>
                  {t.webhookSendTest}
                </button>
                <button type="button" className={subtleBtnClass} onClick={() => rotateSecret(endpoint.id)}>
                  {t.webhookRotateSecret}
                </button>
                <button type="button" className={subtleBtnClass} onClick={() => toggleDeliveries(endpoint.id)}>
                  {t.webhookDeliveries}
                </button>
                {testQueuedFor === endpoint.id && (
                  <span className="text-[#128C4A] dark:text-[#25D366]">{t.webhookTestQueued}</span>
                )}
              </div>

              {deliveriesFor === endpoint.id && (
                <div className="mt-2 border-t border-zinc-200/80 dark:border-zinc-800 pt-2">
                  {deliveries.length === 0 ? (
                    <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.webhookNoDeliveries}</p>
                  ) : (
                    <ul className="space-y-1">
                      {deliveries.map((delivery) => (
                        <li key={delivery.id} className="flex items-center gap-2 text-xs text-zinc-600 dark:text-zinc-400">
                          <span
                            className={`inline-block h-2 w-2 rounded-full ${
                              delivery.status === "delivered"
                                ? "bg-green-500"
                                : delivery.status === "pending"
                                  ? "bg-amber-400"
                                  : "bg-red-500"
                            }`}
                          />
                          <span className="font-medium">{delivery.eventType}</span>
                          <span>{delivery.status}</span>
                          {delivery.lastResponseCode != null && <span>HTTP {delivery.lastResponseCode}</span>}
                          {delivery.lastError && (
                            <span className="truncate max-w-[16rem]" title={delivery.lastError}>
                              {delivery.lastError}
                            </span>
                          )}
                          <span className="ml-auto shrink-0">{new Date(delivery.createdAt).toLocaleString()}</span>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}
            </div>
          ))}
        </div>
      </div>

      {/* API keys */}
      <div className={cardClass}>
        <div className="flex items-center justify-between gap-3 mb-1">
          <h2 className="font-semibold">{t.apiKeysTitle}</h2>
          {!keyFormOpen && (
            <button type="button" className={primaryBtnClass} onClick={() => setKeyFormOpen(true)}>
              {t.apiKeyCreate}
            </button>
          )}
        </div>
        <p className="text-sm text-zinc-500 dark:text-zinc-400 mb-4">{t.apiKeysIntro}</p>

        {keyFormOpen && (
          <div className="mb-4 flex items-center gap-3">
            <input
              type="text"
              className={inputClass}
              placeholder={t.apiKeyNameLabel}
              value={keyName}
              maxLength={128}
              onChange={(e) => setKeyName(e.target.value)}
            />
            <button
              type="button"
              className={primaryBtnClass}
              disabled={creatingKey || !keyName.trim()}
              onClick={createKey}
            >
              {t.apiKeyCreate}
            </button>
            <button type="button" className={subtleBtnClass} onClick={() => setKeyFormOpen(false)}>
              {t.cancel}
            </button>
          </div>
        )}

        {keys.length === 0 ? (
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.apiKeysNone}</p>
        ) : (
          <div className="space-y-3">
            {keys.map((apiKey) => (
              <div
                key={apiKey.id}
                className="rounded-xl border border-zinc-200/80 dark:border-zinc-800 bg-zinc-50 dark:bg-zinc-800/40 px-4 py-3"
              >
                <div className="flex items-center justify-between gap-3">
                  <div className="min-w-0">
                    <div className="text-sm font-medium text-zinc-900 dark:text-zinc-100">
                      {apiKey.name}
                      {apiKey.revokedAt && (
                        <span className="ml-2 inline-block rounded-full bg-red-100 text-red-700 dark:bg-red-900/40 dark:text-red-300 px-2 py-0.5 text-xs font-medium">
                          {t.apiKeyRevoked}
                        </span>
                      )}
                    </div>
                    <div className="mt-0.5 text-xs text-zinc-500 dark:text-zinc-400">
                      <code>
                        {apiKey.keyPrefix}…{apiKey.last4}
                      </code>
                      <span className="ml-3">
                        {t.apiKeyLastUsed}:{" "}
                        {apiKey.lastUsedAt
                          ? new Date(apiKey.lastUsedAt).toLocaleString()
                          : t.apiKeyNeverUsed}
                      </span>
                    </div>
                  </div>
                  {!apiKey.revokedAt && (
                    <button type="button" className={dangerBtnClass} onClick={() => revokeKey(apiKey.id)}>
                      {t.apiKeyRevoke}
                    </button>
                  )}
                </div>
                {revealedKeys[apiKey.id] && (
                  <div className={secretBoxClass}>
                    <span className="font-medium">{t.apiKeyRevealOnce}</span>
                    <div className="mt-1 flex items-center">
                      <code className="break-all">{revealedKeys[apiKey.id]}</code>
                      <CopyButton value={revealedKeys[apiKey.id]} t={t} />
                    </div>
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </div>
    </>
  );
}
