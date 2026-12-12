import { z } from "zod";
import { PET_COLOR_IDS, PET_GLASSES_IDS, PET_HAIR_COLOR_IDS, PET_HAIR_IDS } from "@/lib/assistant-pets";

export const e164PhoneSchema = z.string().regex(
  /^\+[1-9]\d{1,14}$/,
  "Phone number must be in E.164 format (e.g. +5511999999999)"
);

// Uploaded avatars arrive as base64 data URLs (client resizes to 256px JPEG, ~10-30KB);
// the length cap keeps oversized payloads out of the TEXT column.
export const avatarUrlSchema = z
  .string()
  .max(200_000)
  .refine((v) => {
    if (v === "") return true;
    if (v.startsWith("data:")) {
      return /^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/.test(v);
    }
    try {
      const url = new URL(v);
      return url.protocol === "http:" || url.protocol === "https:";
    } catch {
      return false;
    }
  }, "Must be an http(s) image URL or an uploaded image");

// A pet avatar: the colour id, sent together with the pet's JPEG render in avatarUrl. Hair, its
// colour and glasses ride beside it as the rest of the look (absent = none); the backend refuses
// them without a colour, and a hair without a hair colour or the reverse.
export const avatarMascotSchema = z.enum(PET_COLOR_IDS);
export const avatarHairSchema = z.enum(PET_HAIR_IDS);
export const avatarHairColorSchema = z.enum(PET_HAIR_COLOR_IDS);
export const avatarGlassesSchema = z.enum(PET_GLASSES_IDS);

export const botSettingsUpdateSchema = z.object({
  name: z.string().min(1).optional(),
  personality: z.string().min(1).optional(),
  avatarUrl: avatarUrlSchema.optional(),
  avatarMascot: avatarMascotSchema.optional(),
  avatarHair: avatarHairSchema.optional(),
  avatarHairColor: avatarHairColorSchema.optional(),
  avatarGlasses: avatarGlassesSchema.optional(),
  replyMode: z.enum(["ALL", "SELF_ONLY", "WHITELIST"]).optional(),
  whitelistNumbers: z.array(e164PhoneSchema).optional(),
  dailyMessageLimit: z.number().int().positive().nullable().optional(),
  language: z.enum(["en", "es"]).optional(),
  timezone: z.string().min(1).max(64).optional(),
  notificationEmail: z.string().email().or(z.literal("")).nullable().optional(),
  emailAllowlist: z.array(z.string().email()).max(50).optional(),
  whatsappBusinessAccountId: z.string().max(191).or(z.literal("")).optional(),
  // Brand palette for generated creatives: strict #rrggbb (the values end up inside CSS on the
  // rendered artboard). All three together, or all "" to clear — the trio rule is enforced by
  // the backend, which owns the invariant.
  brandBackground: z.string().regex(/^#[0-9a-fA-F]{6}$/).or(z.literal("")).optional(),
  brandText: z.string().regex(/^#[0-9a-fA-F]{6}$/).or(z.literal("")).optional(),
  brandAccent: z.string().regex(/^#[0-9a-fA-F]{6}$/).or(z.literal("")).optional(),
  // Business profile (V105). "" clears a field; absent leaves it untouched. Validation of URL
  // shape, handle and E.164 is the backend's (BusinessProfile record); lengths mirrored here.
  businessWebsite: z.string().url().max(500).or(z.literal("")).optional(),
  businessDescription: z.string().max(500).optional(),
  businessStreet: z.string().max(200).optional(),
  businessCity: z.string().max(120).optional(),
  businessPostalCode: z.string().max(20).optional(),
  businessPhone: e164PhoneSchema.or(z.literal("")).optional(),
  businessInstagram: z.string().regex(/^@?[A-Za-z0-9._]{1,30}$/).or(z.literal("")).optional(),
  businessMapsUrl: z.string().url().max(500).or(z.literal("")).optional(),
});

export type BotSettingsUpdate = z.infer<typeof botSettingsUpdateSchema>;

export const signupSchema = z.object({
  email: z.string().email("Invalid email address"),
  password: z
    .string()
    .min(8, "Password must be at least 8 characters"),
});

export const resendVerificationSchema = z.object({
  email: z.string().email("Invalid email address"),
});

export const forgotPasswordSchema = z.object({
  email: z.string().email("Invalid email address"),
});

export const resetPasswordSchema = z.object({
  token: z.string().min(1, "Token is required"),
  email: z.string().email("Invalid email address"),
  password: z.string().min(8, "Password must be at least 8 characters"),
});
