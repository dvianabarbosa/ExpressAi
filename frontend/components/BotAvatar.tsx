"use client";

import { useState } from "react";
import AssistantMascot from "@/components/landing/AssistantMascot";
import { mascotPropsOf, type PetLook } from "@/lib/assistant-pets";

interface BotAvatarProps {
  name: string;
  avatarUrl: string | null;
  /** The pet's whole look (spec assistant-appearance), from `lookOf(bot)`. When set, the pet is
   *  drawn live and the stored avatarUrl (its JPEG render, kept for WhatsApp) is not shown. */
  pet?: PetLook | null;
  /** Sizing classes, e.g. "w-12 h-12" or "w-14 h-14 text-xl" */
  className: string;
  /** Float, blink and follow the pointer. Only for a single large pet (the assistant page
   *  header); lists stay still. Motion stops under prefers-reduced-motion either way. */
  live?: boolean;
  /** Shows the feet stepping. */
  walking?: boolean;
}

/**
 * An assistant's face: its pet in the chosen look, its photo, or — with neither — the green
 * pet. The pet colour lives only on the pet; nothing around it takes that colour.
 */
export default function BotAvatar({ name, avatarUrl, pet, className, live = false, walking = false }: BotAvatarProps) {
  // A broken URL falls back to the pet instead of the browser's broken-image glyph.
  // Tracking the failed URL (not a boolean) lets a new URL retry without an effect.
  const [failedUrl, setFailedUrl] = useState<string | null>(null);

  if (!pet && avatarUrl && avatarUrl !== failedUrl) {
    return (
      // eslint-disable-next-line @next/next/no-img-element
      <img
        src={avatarUrl}
        alt=""
        onError={() => setFailedUrl(avatarUrl)}
        className={`${className} rounded-full object-cover bg-zinc-100 dark:bg-zinc-800 shrink-0`}
      />
    );
  }

  return (
    <span className={`${className} ${live ? "pet-live" : ""} inline-flex items-center justify-center shrink-0`}>
      <AssistantMascot
        {...mascotPropsOf(pet ?? { color: "green" })}
        still={!live}
        walking={walking}
        title={live ? name : undefined}
        className="h-full w-full"
      />
    </span>
  );
}
