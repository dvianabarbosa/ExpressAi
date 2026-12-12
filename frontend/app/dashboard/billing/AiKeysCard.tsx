"use client";

import { useEffect, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import { AI_KEYS_CHANGED } from "@/components/SpendCapBanner";

/** The owner's own AI provider keys (spec ai-provider-keys). The key is typed into a password
 *  input, sent once to the backend and never shown again: only the last four characters return. */

type Provider = "ANTHROPIC" | "OPENAI" | "GEMINI";
type Status = "NONE" | "ACTIVE" | "FAILING";

interface AiKeyView {
  provider: Provider;
  status: Status;
  last4: string | null;
  failingReason: string | null;
  verifiedAt: string | null;
}

const PROVIDERS: Provider[] = ["ANTHROPIC", "OPENAI", "GEMINI"];

const COPY = {
  en: {
    title: "Your AI keys",
    intro:
      "Every plan includes a monthly AI allowance. Add your own key and your assistant keeps answering after it, billed to your provider account instead of ours.",
    names: { ANTHROPIC: "Anthropic", OPENAI: "OpenAI", GEMINI: "Gemini" } as Record<Provider, string>,
    unlocks: {
      ANTHROPIC: "AI replies once the free allowance is used",
      OPENAI: "Voice notes and voice calls",
      GEMINI: "AI image designs",
    } as Record<Provider, string>,
    status: { NONE: "No key", ACTIVE: "Active", FAILING: "Not working" } as Record<Status, string>,
    failing: {
      INVALID_KEY: "The provider rejected this key. Replace it with a valid one.",
      NO_CREDIT: "The provider says this account is out of credit. Top it up or replace the key.",
      PERMISSION: "The provider says this key isn't allowed to do that. Replace it.",
    } as Record<string, string>,
    failingDefault: "The provider refused this key. Replace it.",
    keyLabel: (name: string) => `${name} API key`,
    add: "Add key",
    replace: "Replace key",
    remove: "Remove",
    save: "Save",
    saving: "Checking…",
    cancel: "Cancel",
    endsIn: (last4: string) => `ends in ${last4}`,
    saved: "Key saved.",
    removed: "Key removed.",
    rejected: "The provider didn't accept that key. Check it and try again.",
    unreachable: "We couldn't reach the provider to check the key. Try again in a moment.",
    error: "Something went wrong. Try again.",
    loadError: "We couldn't load your keys.",
    loading: "Loading…",
    storedNote: "Keys are stored encrypted and never shown again.",
  },
  es: {
    title: "Tus claves de IA",
    intro:
      "Todos los planes incluyen un presupuesto mensual de IA. Añade tu propia clave y tu asistente seguirá respondiendo después, con el coste en tu cuenta del proveedor y no en la nuestra.",
    names: { ANTHROPIC: "Anthropic", OPENAI: "OpenAI", GEMINI: "Gemini" } as Record<Provider, string>,
    unlocks: {
      ANTHROPIC: "Respuestas con IA cuando se agota el presupuesto gratuito",
      OPENAI: "Notas de voz y llamadas de voz",
      GEMINI: "Diseños de imagen con IA",
    } as Record<Provider, string>,
    status: { NONE: "Sin clave", ACTIVE: "Activa", FAILING: "No funciona" } as Record<Status, string>,
    failing: {
      INVALID_KEY: "El proveedor ha rechazado esta clave. Sustitúyela por una válida.",
      NO_CREDIT: "El proveedor indica que la cuenta se ha quedado sin crédito. Recárgala o cambia la clave.",
      PERMISSION: "El proveedor indica que esta clave no tiene permiso para eso. Sustitúyela.",
    } as Record<string, string>,
    failingDefault: "El proveedor ha rechazado esta clave. Sustitúyela.",
    keyLabel: (name: string) => `Clave de API de ${name}`,
    add: "Añadir clave",
    replace: "Cambiar clave",
    remove: "Quitar",
    save: "Guardar",
    saving: "Comprobando…",
    cancel: "Cancelar",
    endsIn: (last4: string) => `termina en ${last4}`,
    saved: "Clave guardada.",
    removed: "Clave eliminada.",
    rejected: "El proveedor no ha aceptado esa clave. Revísala e inténtalo de nuevo.",
    unreachable: "No hemos podido contactar con el proveedor para comprobar la clave. Inténtalo en un momento.",
    error: "Algo ha salido mal. Inténtalo de nuevo.",
    loadError: "No hemos podido cargar tus claves.",
    loading: "Cargando…",
    storedNote: "Las claves se guardan cifradas y no se vuelven a mostrar.",
  },
  va: {
    title: "Les teues claus d'IA",
    intro:
      "Tots els plans inclouen un pressupost mensual d'IA. Afig la teua pròpia clau i el teu assistent continuarà responent després, amb el cost al teu compte del proveïdor i no al nostre.",
    names: { ANTHROPIC: "Anthropic", OPENAI: "OpenAI", GEMINI: "Gemini" } as Record<Provider, string>,
    unlocks: {
      ANTHROPIC: "Respostes amb IA quan s'esgota el pressupost gratuït",
      OPENAI: "Notes de veu i cridades de veu",
      GEMINI: "Dissenys d'imatge amb IA",
    } as Record<Provider, string>,
    status: { NONE: "Sense clau", ACTIVE: "Activa", FAILING: "No funciona" } as Record<Status, string>,
    failing: {
      INVALID_KEY: "El proveïdor ha rebutjat esta clau. Substitueix-la per una de vàlida.",
      NO_CREDIT: "El proveïdor indica que el compte s'ha quedat sense crèdit. Recarrega'l o canvia la clau.",
      PERMISSION: "El proveïdor indica que esta clau no té permís per a això. Substitueix-la.",
    } as Record<string, string>,
    failingDefault: "El proveïdor ha rebutjat esta clau. Substitueix-la.",
    keyLabel: (name: string) => `Clau d'API de ${name}`,
    add: "Afegir clau",
    replace: "Canviar clau",
    remove: "Llevar",
    save: "Guardar",
    saving: "Comprovant…",
    cancel: "Cancel·lar",
    endsIn: (last4: string) => `acaba en ${last4}`,
    saved: "Clau guardada.",
    removed: "Clau eliminada.",
    rejected: "El proveïdor no ha acceptat eixa clau. Revisa-la i torna-ho a provar.",
    unreachable: "No hem pogut contactar amb el proveïdor per a comprovar la clau. Torna-ho a provar d'ací a un moment.",
    error: "Alguna cosa ha eixit mal. Torna-ho a provar.",
    loadError: "No hem pogut carregar les teues claus.",
    loading: "Carregant…",
    storedNote: "Les claus es guarden xifrades i no es tornen a mostrar.",
  },
};

const PILL: Record<Status, string> = {
  NONE: "bg-zinc-100 text-zinc-600 dark:bg-zinc-800 dark:text-zinc-300",
  ACTIVE: "bg-green-100 text-green-800 dark:bg-green-900/30 dark:text-green-200",
  FAILING: "bg-amber-100 text-amber-800 dark:bg-amber-900/30 dark:text-amber-200",
};

const secondaryBtn =
  "min-h-[44px] border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 text-sm font-medium px-4 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50";
const primaryBtn =
  "min-h-[44px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950 disabled:opacity-50";

export default function AiKeysCard({ onChange }: { onChange?: () => void }) {
  const { lang } = useLanguage();
  const c = pick(COPY, lang);
  const [keys, setKeys] = useState<AiKeyView[] | null>(null);
  const [loadFailed, setLoadFailed] = useState(false);
  const [editing, setEditing] = useState<Provider | null>(null);
  const [draft, setDraft] = useState("");
  const [busy, setBusy] = useState<Provider | null>(null);
  const [message, setMessage] = useState<{ provider: Provider; text: string; ok: boolean } | null>(
    null,
  );

  function load() {
    fetch("/api/account/ai-keys")
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then((data) => {
        if (Array.isArray(data)) {
          setKeys(data);
          setLoadFailed(false);
        }
      })
      .catch(() => setLoadFailed(true));
  }

  useEffect(load, []);

  function view(provider: Provider): AiKeyView {
    return (
      keys?.find((k) => k.provider === provider) ?? {
        provider,
        status: "NONE",
        last4: null,
        failingReason: null,
        verifiedAt: null,
      }
    );
  }

  function startEditing(provider: Provider) {
    setEditing(provider);
    setDraft("");
    setMessage(null);
  }

  function stopEditing() {
    setEditing(null);
    setDraft("");
  }

  async function save(provider: Provider) {
    const apiKey = draft.trim();
    if (!apiKey || busy) return;
    setBusy(provider);
    setMessage(null);
    try {
      const res = await fetch(`/api/account/ai-keys/${provider.toLowerCase()}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ apiKey }),
      });
      if (res.ok) {
        stopEditing();
        setMessage({ provider, text: c.saved, ok: true });
        load();
        onChange?.();
        window.dispatchEvent(new Event(AI_KEYS_CHANGED));
      } else {
        const data = await res.json().catch(() => ({}));
        const text =
          data?.code === "ai_key_rejected"
            ? c.rejected
            : data?.code === "ai_key_unreachable"
              ? c.unreachable
              : c.error;
        setMessage({ provider, text, ok: false });
      }
    } catch {
      setMessage({ provider, text: c.error, ok: false });
    } finally {
      setBusy(null);
    }
  }

  async function remove(provider: Provider) {
    if (busy) return;
    setBusy(provider);
    setMessage(null);
    try {
      const res = await fetch(`/api/account/ai-keys/${provider.toLowerCase()}`, {
        method: "DELETE",
      });
      if (res.ok) {
        setMessage({ provider, text: c.removed, ok: true });
        load();
        onChange?.();
        window.dispatchEvent(new Event(AI_KEYS_CHANGED));
      } else {
        setMessage({ provider, text: c.error, ok: false });
      }
    } catch {
      setMessage({ provider, text: c.error, ok: false });
    } finally {
      setBusy(null);
    }
  }

  return (
    <section
      id="ai-keys"
      aria-labelledby="ai-keys-title"
      className="scroll-mt-6 bg-white dark:bg-zinc-900 rounded-2xl border border-zinc-100 dark:border-zinc-800 p-6"
    >
      <h2 id="ai-keys-title" className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">
        {c.title}
      </h2>
      <p className="mt-1 text-sm text-zinc-500 dark:text-zinc-400">{c.intro}</p>

      {loadFailed && !keys && (
        <p role="alert" className="mt-4 text-sm text-red-600 dark:text-red-400">
          {c.loadError}
        </p>
      )}
      {!keys && !loadFailed && (
        <p className="mt-4 text-sm text-zinc-500 dark:text-zinc-400">{c.loading}</p>
      )}

      {keys && (
        <ul className="mt-4 divide-y divide-zinc-100 dark:divide-zinc-800">
          {PROVIDERS.map((provider) => {
            const k = view(provider);
            const name = c.names[provider];
            const isEditing = editing === provider;
            const working = busy === provider;
            const inputId = `ai-key-${provider.toLowerCase()}`;
            return (
              <li key={provider} className="py-4 first:pt-0 last:pb-0">
                <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
                  <div className="min-w-0 flex-1">
                    <p className="flex flex-wrap items-center gap-2 text-sm font-medium text-zinc-800 dark:text-zinc-100">
                      {name}
                      <span
                        className={`rounded-full px-2 py-0.5 text-xs font-medium ${PILL[k.status]}`}
                      >
                        {c.status[k.status]}
                      </span>
                      {k.status !== "NONE" && k.last4 && (
                        <span className="text-xs font-normal text-zinc-500 dark:text-zinc-400">
                          {c.endsIn(k.last4)}
                        </span>
                      )}
                    </p>
                    <p className="text-xs text-zinc-500 dark:text-zinc-400">{c.unlocks[provider]}</p>
                  </div>
                  {!isEditing && (
                    <div className="flex gap-2">
                      <button
                        type="button"
                        disabled={!!busy}
                        onClick={() => startEditing(provider)}
                        className={k.status === "NONE" && provider === "ANTHROPIC" ? primaryBtn : secondaryBtn}
                        aria-label={`${k.status === "NONE" ? c.add : c.replace} — ${name}`}
                      >
                        {k.status === "NONE" ? c.add : c.replace}
                      </button>
                      {k.status !== "NONE" && (
                        <button
                          type="button"
                          disabled={!!busy}
                          onClick={() => remove(provider)}
                          className={secondaryBtn}
                          aria-label={`${c.remove} — ${name}`}
                        >
                          {c.remove}
                        </button>
                      )}
                    </div>
                  )}
                </div>

                {k.status === "FAILING" && (
                  <p className="mt-2 text-sm text-amber-800 dark:text-amber-200">
                    {(k.failingReason && c.failing[k.failingReason]) || c.failingDefault}
                  </p>
                )}

                {isEditing && (
                  <form
                    className="mt-3 flex flex-col gap-2 sm:flex-row sm:items-end"
                    onSubmit={(e) => {
                      e.preventDefault();
                      save(provider);
                    }}
                  >
                    <div className="flex-1">
                      <label htmlFor={inputId} className="sr-only">
                        {c.keyLabel(name)}
                      </label>
                      <input
                        id={inputId}
                        type="password"
                        autoComplete="off"
                        spellCheck={false}
                        autoFocus
                        maxLength={512}
                        value={draft}
                        onChange={(e) => setDraft(e.target.value)}
                        placeholder={c.keyLabel(name)}
                        className="min-h-[44px] w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
                      />
                    </div>
                    <div className="flex gap-2">
                      <button type="submit" disabled={working || !draft.trim()} className={primaryBtn}>
                        {working ? c.saving : c.save}
                      </button>
                      <button
                        type="button"
                        disabled={working}
                        onClick={stopEditing}
                        className={secondaryBtn}
                      >
                        {c.cancel}
                      </button>
                    </div>
                  </form>
                )}

                {message?.provider === provider && (
                  <p
                    role={message.ok ? "status" : "alert"}
                    className={`mt-2 text-sm ${
                      message.ok
                        ? "text-green-700 dark:text-green-300"
                        : "text-red-600 dark:text-red-400"
                    }`}
                  >
                    {message.text}
                  </p>
                )}
              </li>
            );
          })}
        </ul>
      )}

      <p className="mt-4 text-xs text-zinc-400 dark:text-zinc-500">{c.storedNote}</p>
    </section>
  );
}
