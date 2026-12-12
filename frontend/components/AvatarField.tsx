"use client";

import { useEffect, useRef, useState } from "react";
import { useLanguage, pick } from "@/lib/language-context";
import { translations } from "@/lib/translations";
import AssistantMascot from "@/components/landing/AssistantMascot";
import {
  PET_COLORS,
  PET_GLASSES,
  PET_HAIRS,
  PET_HAIR_COLORS,
  lookOf,
  mascotPropsOf,
  petColor,
} from "@/lib/assistant-pets";
import BotAvatar from "./BotAvatar";

// 512 keeps the data URL a few tens of KB while staying sharp when pushed to WhatsApp,
// whose profile photos render at up to 640px.
const AVATAR_SIZE = 512;

// Downscale + center-crop to a square JPEG data URL so uploaded avatars stay a few
// kilobytes and fit the existing bots.avatar_url TEXT column — no file storage needed.
function fileToAvatarDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const objectUrl = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      URL.revokeObjectURL(objectUrl);
      const side = Math.min(img.width, img.height);
      if (!side) return reject(new Error("empty image"));
      const canvas = document.createElement("canvas");
      canvas.width = AVATAR_SIZE;
      canvas.height = AVATAR_SIZE;
      const ctx = canvas.getContext("2d");
      if (!ctx) return reject(new Error("no canvas context"));
      // JPEG has no alpha channel; paint white so transparent PNGs don't turn black.
      ctx.fillStyle = "#ffffff";
      ctx.fillRect(0, 0, AVATAR_SIZE, AVATAR_SIZE);
      ctx.drawImage(
        img,
        (img.width - side) / 2,
        (img.height - side) / 2,
        side,
        side,
        0,
        0,
        AVATAR_SIZE,
        AVATAR_SIZE,
      );
      resolve(canvas.toDataURL("image/jpeg", 0.85));
    };
    img.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      reject(new Error("could not decode image"));
    };
    img.src = objectUrl;
  });
}

/**
 * Rasterises the pet drawn in `svg` to a 512×512 JPEG on white, centred at ~80%. That JPEG is
 * stored as the avatar image so the WhatsApp profile push and every other image reader work
 * unchanged (spec assistant-appearance); the dashboard itself draws the pet live.
 */
function petSvgToJpegDataUrl(svg: SVGSVGElement): Promise<string> {
  return new Promise((resolve, reject) => {
    const clone = svg.cloneNode(true) as SVGSVGElement;
    const [, , vw, vh] = (svg.getAttribute("viewBox") ?? "0 -34 240 266").split(/\s+/).map(Number);
    clone.setAttribute("width", String(vw));
    clone.setAttribute("height", String(vh));
    clone.removeAttribute("class");
    const markup = new XMLSerializer().serializeToString(clone);
    const url = URL.createObjectURL(new Blob([markup], { type: "image/svg+xml" }));
    const img = new Image();
    img.onload = () => {
      URL.revokeObjectURL(url);
      const canvas = document.createElement("canvas");
      canvas.width = AVATAR_SIZE;
      canvas.height = AVATAR_SIZE;
      const ctx = canvas.getContext("2d");
      if (!ctx) return reject(new Error("no canvas context"));
      ctx.fillStyle = "#ffffff";
      ctx.fillRect(0, 0, AVATAR_SIZE, AVATAR_SIZE);
      const scale = (AVATAR_SIZE * 0.8) / Math.max(vw, vh);
      const w = vw * scale;
      const h = vh * scale;
      ctx.drawImage(img, (AVATAR_SIZE - w) / 2, (AVATAR_SIZE - h) / 2, w, h);
      resolve(canvas.toDataURL("image/jpeg", 0.9));
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error("could not render the pet"));
    };
    img.src = url;
  });
}

/** An assistant's appearance: the pet with its look (and the JPEG render), or a photo. */
export interface AvatarValue {
  avatarUrl: string;
  /** Pet colour id, or "" when the avatar is a photo or there is none. */
  avatarMascot: string;
  /** Hair id, or "" for none. Always "" when `avatarMascot` is. */
  avatarHair: string;
  /** Hair colour id; set exactly when `avatarHair` is, "" otherwise. */
  avatarHairColor: string;
  /** Glasses id, or "" for none. Always "" when `avatarMascot` is. */
  avatarGlasses: string;
}

/** The look fields of a value that is not a pet (a photo, a URL, or nothing). */
export const NO_LOOK = { avatarMascot: "", avatarHair: "", avatarHairColor: "", avatarGlasses: "" } as const;

const pill =
  "block rounded-full border border-zinc-200 dark:border-zinc-700 px-3 py-1 text-sm text-zinc-700 dark:text-zinc-200 transition-colors peer-checked:border-zinc-900 dark:peer-checked:border-zinc-100 peer-checked:bg-zinc-900 dark:peer-checked:bg-zinc-100 peer-checked:text-white dark:peer-checked:text-zinc-900 peer-focus-visible:ring-2 peer-focus-visible:ring-[#25D366] peer-focus-visible:ring-offset-2 dark:peer-focus-visible:ring-offset-zinc-900";

function PillGroup({
  name,
  label,
  options,
  selected,
  onSelect,
}: {
  name: string;
  label: string;
  options: { id: string; label: string }[];
  selected: string;
  onSelect: (id: string) => void;
}) {
  return (
    <div>
      <p className="text-sm text-zinc-700 dark:text-zinc-200">{label}</p>
      <div className="mt-0.5 flex flex-wrap gap-x-2">
        {options.map((opt) => (
          <label key={opt.id || "none"} className="relative cursor-pointer py-2">
            <input
              type="radio"
              name={name}
              value={opt.id}
              checked={selected === opt.id}
              onChange={() => onSelect(opt.id)}
              className="peer sr-only"
            />
            <span className={pill}>{opt.label}</span>
          </label>
        ))}
      </div>
    </div>
  );
}

interface AvatarFieldProps {
  botName: string;
  label: string;
  value: AvatarValue;
  onChange: (value: AvatarValue) => void;
}

export default function AvatarField({ botName, label, value, onChange }: AvatarFieldProps) {
  const { lang } = useLanguage();
  const t = translations[lang];
  const fileInputRef = useRef<HTMLInputElement>(null);
  const petRef = useRef<HTMLDivElement>(null);
  const [uploadError, setUploadError] = useState("");
  // Photo mode is explicit: an owner may want to paste a URL before there is any image.
  const [photoMode, setPhotoMode] = useState(false);

  const isPet = !!value.avatarMascot;
  const showPhoto = photoMode || (!isPet && !!value.avatarUrl);
  const isUploadedImage = value.avatarUrl.startsWith("data:");
  const pet = petColor(value.avatarMascot);
  const look = lookOf(value) ?? { color: pet.id };

  // A chosen pet whose render is not stored yet (just picked) gets rendered from the preview.
  // Latest onChange/value through a ref so the effect only re-runs when the look changes.
  const latest = useRef({ value, onChange });
  latest.current = { value, onChange };
  useEffect(() => {
    if (!value.avatarMascot || value.avatarUrl) return;
    const svg = petRef.current?.querySelector("svg");
    if (!svg) return;
    let cancelled = false;
    petSvgToJpegDataUrl(svg)
      .then((jpeg) => {
        const { value: v, onChange: change } = latest.current;
        const sameLook =
          v.avatarMascot === value.avatarMascot &&
          v.avatarHair === value.avatarHair &&
          v.avatarHairColor === value.avatarHairColor &&
          v.avatarGlasses === value.avatarGlasses;
        if (!cancelled && sameLook && !v.avatarUrl) change({ ...v, avatarUrl: jpeg });
      })
      .catch(() => setUploadError(t.avatarUploadError));
    return () => {
      cancelled = true;
    };
  }, [
    value.avatarMascot,
    value.avatarHair,
    value.avatarHairColor,
    value.avatarGlasses,
    value.avatarUrl,
    t.avatarUploadError,
  ]);

  /** Any change to the look drops the stored render; the effect above redraws it. */
  function changeLook(patch: Partial<Omit<AvatarValue, "avatarUrl">>) {
    setUploadError("");
    setPhotoMode(false);
    onChange({ ...value, avatarMascot: value.avatarMascot || pet.id, ...patch, avatarUrl: "" });
  }

  function choosePet(id: string) {
    if (id !== value.avatarMascot) changeLook({ avatarMascot: id });
    else {
      setUploadError("");
      setPhotoMode(false);
    }
  }

  function chooseHair(id: string) {
    if (id === value.avatarHair) return;
    changeLook(
      id ? { avatarHair: id, avatarHairColor: value.avatarHairColor || "blond" } : { avatarHair: "", avatarHairColor: "" },
    );
  }

  async function handleFileChange(e: React.ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    e.target.value = ""; // allow re-selecting the same file
    if (!file) return;
    setUploadError("");
    try {
      onChange({ ...NO_LOOK, avatarUrl: await fileToAvatarDataUrl(file) });
    } catch {
      setUploadError(t.avatarUploadError);
    }
  }

  const linkButton =
    "text-sm font-medium text-zinc-600 dark:text-zinc-300 underline decoration-zinc-300 dark:decoration-zinc-600 underline-offset-4 hover:text-zinc-900 dark:hover:text-zinc-100 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] rounded";

  return (
    <div>
      <span className="block text-sm font-medium text-zinc-700 dark:text-zinc-200 mb-2">{label}</span>

      {!showPhoto ? (
        <fieldset>
          <legend className="sr-only">{t.petColorLabel}</legend>
          <div className="flex items-center gap-4">
            {/* The live preview doubles as the render source for the stored JPEG. */}
            <div ref={petRef} className="pet-live w-16 shrink-0">
              <AssistantMascot {...mascotPropsOf(look)} still title={botName || undefined} className="h-auto w-full" />
            </div>
            <div className="min-w-0">
              <p className="text-sm text-zinc-700 dark:text-zinc-200">
                {t.petColorLabel} <span className="text-zinc-500 dark:text-zinc-400">· {pick(pet.name, lang)}</span>
              </p>
              <div className="mt-0.5 -mx-1.5 flex flex-wrap gap-0.5">
                {PET_COLORS.map((opt) => (
                  <label key={opt.id} className="relative cursor-pointer p-1.5">
                    <input
                      type="radio"
                      name="avatar-pet"
                      value={opt.id}
                      checked={(value.avatarMascot || "") === opt.id}
                      onChange={() => choosePet(opt.id)}
                      className="peer sr-only"
                      aria-label={pick(opt.name, lang)}
                    />
                    <span
                      className="block h-8 w-8 rounded-full ring-1 ring-inset ring-black/10 dark:ring-white/15 transition-transform duration-150 peer-checked:scale-110 peer-checked:ring-2 peer-checked:ring-zinc-900 dark:peer-checked:ring-zinc-100 peer-checked:ring-offset-2 dark:peer-checked:ring-offset-zinc-900 peer-focus-visible:ring-2 peer-focus-visible:ring-[#25D366] peer-focus-visible:ring-offset-2"
                      style={{ background: opt.palette.body }}
                      aria-hidden="true"
                    />
                  </label>
                ))}
              </div>
            </div>
          </div>
          <div className="mt-3 space-y-1">
            <PillGroup
              name="avatar-hair"
              label={t.petHairLabel}
              options={[
                { id: "", label: t.petNone },
                ...PET_HAIRS.map((h) => ({ id: h.id, label: pick(h.name, lang) })),
              ]}
              selected={value.avatarHair}
              onSelect={chooseHair}
            />
            {value.avatarHair && (
              <div>
                <p className="text-sm text-zinc-700 dark:text-zinc-200">{t.petHairColorLabel}</p>
                <div className="mt-0.5 -mx-1.5 flex flex-wrap gap-0.5">
                  {PET_HAIR_COLORS.map((opt) => (
                    <label key={opt.id} className="relative cursor-pointer p-1.5">
                      <input
                        type="radio"
                        name="avatar-hair-color"
                        value={opt.id}
                        checked={value.avatarHairColor === opt.id}
                        onChange={() => changeLook({ avatarHairColor: opt.id })}
                        className="peer sr-only"
                        aria-label={pick(opt.name, lang)}
                      />
                      <span
                        className="block h-8 w-8 rounded-full ring-1 ring-inset ring-black/10 dark:ring-white/15 transition-transform duration-150 peer-checked:scale-110 peer-checked:ring-2 peer-checked:ring-zinc-900 dark:peer-checked:ring-zinc-100 peer-checked:ring-offset-2 dark:peer-checked:ring-offset-zinc-900 peer-focus-visible:ring-2 peer-focus-visible:ring-[#25D366] peer-focus-visible:ring-offset-2"
                        style={{ background: opt.fill }}
                        aria-hidden="true"
                      />
                    </label>
                  ))}
                </div>
              </div>
            )}
            <PillGroup
              name="avatar-glasses"
              label={t.petGlassesLabel}
              options={[
                { id: "", label: t.petNone },
                ...PET_GLASSES.map((g) => ({ id: g.id, label: pick(g.name, lang) })),
              ]}
              selected={value.avatarGlasses}
              onSelect={(id) => id !== value.avatarGlasses && changeLook({ avatarGlasses: id })}
            />
          </div>
          <p className="mt-2 text-xs text-zinc-500 dark:text-zinc-400">{t.petAvatarNote}</p>
          <button type="button" onClick={() => setPhotoMode(true)} className={`mt-2 ${linkButton}`}>
            {t.usePhotoInstead}
          </button>
        </fieldset>
      ) : (
        <>
          <div className="flex items-center gap-3 mb-2">
            <BotAvatar name={botName || "?"} avatarUrl={value.avatarUrl || null} className="w-12 h-12" />
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="text-sm font-medium border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 hover:border-zinc-300 dark:hover:border-zinc-600 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] dark:text-zinc-100"
            >
              {t.uploadAvatarImage}
            </button>
            {value.avatarUrl && (
              <button
                type="button"
                onClick={() => {
                  setUploadError("");
                  onChange({ ...NO_LOOK, avatarUrl: "" });
                }}
                className="text-sm font-medium text-zinc-500 dark:text-zinc-400 hover:text-red-600 dark:hover:text-red-400 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] rounded"
              >
                {t.removeAvatar}
              </button>
            )}
            <input
              ref={fileInputRef}
              type="file"
              accept="image/*"
              className="hidden"
              onChange={handleFileChange}
            />
          </div>
          {isUploadedImage ? (
            <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.avatarUploadedNote}</p>
          ) : (
            <input
              type="url"
              value={value.avatarUrl}
              onChange={(e) => {
                setUploadError("");
                onChange({ ...NO_LOOK, avatarUrl: e.target.value });
              }}
              placeholder="https://example.com/avatar.png"
              className="w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-4 py-2.5 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500"
            />
          )}
          <button type="button" onClick={() => choosePet(value.avatarMascot || "green")} className={`mt-2 ${linkButton}`}>
            {t.usePetInstead}
          </button>
        </>
      )}
      {uploadError && (
        <p className="text-xs text-red-600 dark:text-red-400 mt-1" role="alert">
          {uploadError}
        </p>
      )}
    </div>
  );
}
