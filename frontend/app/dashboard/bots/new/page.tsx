"use client";

import { useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import { HR_PERSONALITY_PLACEHOLDER, IS_HR } from "@/lib/flavor";
import AvatarField from "@/components/AvatarField";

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
