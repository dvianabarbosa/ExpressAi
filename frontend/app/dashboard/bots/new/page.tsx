"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import { useLanguage, pick } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { HR_PERSONALITY_PLACEHOLDER, IS_HR } from "@/lib/flavor";
import AvatarField from "@/components/AvatarField";
import { useAdminRequired } from "@/app/dashboard/useAdminRequired";

const COPY = {
  en: {
    title: "First, your admin assistant",
    body: "Your admin assistant creates and looks after your other assistants from WhatsApp. Put it on your phone and it will help you create this one.",
    go: "Put it on my phone",
  },
  es: {
    title: "Primero, tu asistente de administración",
    body: "Tu asistente de administración crea y cuida a los demás desde WhatsApp. Pásalo a tu teléfono y te ayudará a crear este.",
    go: "Pasarlo a mi teléfono",
  },
  va: {
    title: "Primer, el teu assistent d'administració",
    body: "El teu assistent d'administració crea i cuida els altres des de WhatsApp. Passa'l al teu telèfon i t'ajudarà a crear este.",
    go: "Passar-lo al meu telèfon",
  },
};

/**
 * Create an assistant (spec assistant-workspace): a name, a face, and what the business does.
 * No channel is asked for or warned about — the new assistant's page opens on its test chat, and
 * WhatsApp is connected from there whenever the owner is ready.
 */
export default function NewBotPage() {
  const router = useRouter();
  // HR flavor: no personality input — the backend replaces whatever is sent with the
  // fixed HR system prompt; the placeholder just satisfies the DTO's non-blank check.
  const [form, setForm] = useState({
    name: "",
    personality: IS_HR ? HR_PERSONALITY_PLACEHOLDER : "",
    avatarUrl: "",
    // Green pet preselected; the picker fills in its JPEG render.
    avatarMascot: "green",
    avatarHair: "",
    avatarHairColor: "",
    avatarGlasses: "",
  });
  const adminRequired = useAdminRequired();
  const [refused, setRefused] = useState(false);
  // The home page shows the pet and the phone to an owner without assistants, the account page
  // links the phone of one who has them.
  const [hasAssistants, setHasAssistants] = useState(false);
  const blocked = refused || adminRequired;
  useEffect(() => {
    if (!blocked) return;
    fetch("/api/bots")
      .then((r) => r.json())
      .then((bots) => setHasAssistants(Array.isArray(bots) && bots.length > 0))
      .catch(() => {});
  }, [blocked]);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const [descriptionMissing, setDescriptionMissing] = useState(false);
  const descriptionRef = useRef<HTMLTextAreaElement>(null);
  const { lang } = useLanguage();
  const t = translations[lang];

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!form.personality.trim()) {
      setError(t.newAssistantDescriptionRequired);
      setDescriptionMissing(true);
      descriptionRef.current?.focus();
      return;
    }
    setDescriptionMissing(false);
    setSubmitting(true);
    setError("");

    try {
      const res = await fetch("/api/bots", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: form.name,
          personality: form.personality,
          avatarUrl: form.avatarUrl,
          // Only with its render: a pet whose JPEG is still being drawn goes as no avatar.
          avatarMascot: form.avatarMascot && form.avatarUrl ? form.avatarMascot : undefined,
          // The accessories ride with the pet, and each only when chosen (the proxy refuses "").
          avatarHair: form.avatarMascot && form.avatarUrl && form.avatarHair ? form.avatarHair : undefined,
          avatarHairColor:
            form.avatarMascot && form.avatarUrl && form.avatarHair ? form.avatarHairColor || undefined : undefined,
          avatarGlasses: form.avatarMascot && form.avatarUrl && form.avatarGlasses ? form.avatarGlasses : undefined,
        }),
      });

      if (!res.ok) {
        const data = await res.json();
        if (String(data.error).includes("manager_link_required")) {
          setRefused(true);
          return;
        }
        throw new Error(data.error || t.errorCreating);
      }

      const bot = await res.json();
      router.push(`/bots/${bot.id}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : t.somethingWentWrong);
    } finally {
      setSubmitting(false);
    }
  }

  if (adminRequired === undefined) return null;
  if (blocked) {
    const c = pick(COPY, lang);
    return (
      <div className="max-w-xl rounded-xl border border-zinc-100 bg-white p-6 dark:border-zinc-800 dark:bg-zinc-900">
        <h1 className="text-xl font-bold md:text-2xl">{c.title}</h1>
        <p className="mt-2 text-sm text-zinc-600 dark:text-zinc-300">{c.body}</p>
        <Link
          href={hasAssistants ? "/account" : "/"}
          className="mt-5 inline-flex min-h-[40px] items-center rounded-lg bg-[#25D366] px-4 py-2 text-sm font-medium text-[#052e16] transition-colors hover:bg-[#1ebe5d] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900"
        >
          {c.go}
        </Link>
      </div>
    );
  }

  return (
    <div className="max-w-xl">
      <h1 className="text-2xl font-bold mb-6">{t.createNewBot}</h1>

      <form
        onSubmit={handleSubmit}
        noValidate
        className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 space-y-6"
      >
        {error && (
          <div role="alert" className="bg-red-50 dark:bg-red-900/30 text-red-700 dark:text-red-300 text-sm px-4 py-3 rounded-lg">
            {error}
          </div>
        )}

        <div>
          <label htmlFor="assistant-name" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
            {t.botName}
          </label>
          <input
            id="assistant-name"
            type="text"
            required
            value={form.name}
            onChange={(e) => setForm({ ...form, name: e.target.value })}
            className="w-full border border-zinc-200 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-100 dark:placeholder-zinc-500"
            placeholder={t.botNamePlaceholder}
          />
        </div>

        <AvatarField
          botName={form.name}
          label={t.appearanceLabel}
          value={{
            avatarUrl: form.avatarUrl,
            avatarMascot: form.avatarMascot,
            avatarHair: form.avatarHair,
            avatarHairColor: form.avatarHairColor,
            avatarGlasses: form.avatarGlasses,
          }}
          onChange={(avatar) => setForm((f) => ({ ...f, ...avatar }))}
        />

        {!IS_HR && (
          <div>
            <label htmlFor="assistant-business" className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-1">
              {t.newAssistantDescriptionLabel}
            </label>
            <p id="assistant-business-hint" className="text-xs text-zinc-500 dark:text-zinc-400 mb-2">
              {t.newAssistantDescriptionHint}
            </p>
            <textarea
              id="assistant-business"
              ref={descriptionRef}
              aria-describedby="assistant-business-hint"
              aria-invalid={descriptionMissing || undefined}
              required
              rows={6}
              value={form.personality}
              onChange={(e) => setForm({ ...form, personality: e.target.value })}
              className="w-full border border-zinc-200 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition resize-y dark:bg-zinc-900 dark:border-zinc-700 dark:text-zinc-100 dark:placeholder-zinc-500"
              placeholder={t.newAssistantDescriptionPlaceholder}
            />
          </div>
        )}

        <button
          type="submit"
          disabled={submitting || !form.name.trim()}
          className="w-full bg-[#25D366] text-[#052e16] font-semibold py-3 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-950 disabled:opacity-50"
        >
          {submitting ? t.creating : t.createBot.replace(/^\+\s*/, "")}
        </button>
      </form>
    </div>
  );
}
