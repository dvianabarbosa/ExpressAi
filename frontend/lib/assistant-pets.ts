import type { MascotPalette } from "@/components/landing/AssistantMascot";
import type { Localized } from "@/lib/language-context";

/**
 * The look an assistant's pet may wear: one set of lists for the landing simulator and the
 * dashboard (spec assistant-appearance). The ids are also declared in the backend enums
 * `com.expressai.domain.enums.AssistantPetColor`, `AssistantPetHair`, `AssistantPetHairColor` and
 * `AssistantPetGlasses`, which reject any other value — change both sides together (and V131's
 * columns if the shape changes); each enum's `*Test` pins the backend list in this order. The look
 * is saved and cleared as a whole.
 */
export type PetColorId = "green" | "sky" | "sunflower" | "coral" | "lilac" | "tangerine" | "night";

export type PetColor = { id: PetColorId; name: Required<Localized>; palette: MascotPalette };

export const PET_COLORS: readonly PetColor[] = [
  { id: "green", name: { es: "Verde", en: "Green", va: "Verd" }, palette: { body: "#25D366", pupil: "#052e16", mouth: "#052e16" } },
  { id: "sky", name: { es: "Cielo", en: "Sky", va: "Cel" }, palette: { body: "#38BDF8", pupil: "#082f49", mouth: "#082f49" } },
  { id: "sunflower", name: { es: "Girasol", en: "Sunflower", va: "Gira-sol" }, palette: { body: "#FACC15", pupil: "#422006", mouth: "#422006" } },
  { id: "coral", name: { es: "Coral", en: "Coral", va: "Corall" }, palette: { body: "#FB7185", pupil: "#4c0519", mouth: "#4c0519" } },
  { id: "lilac", name: { es: "Lila", en: "Lilac", va: "Lila" }, palette: { body: "#A78BFA", pupil: "#2e1065", mouth: "#2e1065" } },
  { id: "tangerine", name: { es: "Mandarina", en: "Tangerine", va: "Mandarina" }, palette: { body: "#FB923C", pupil: "#431407", mouth: "#431407" } },
  { id: "night", name: { es: "Noche", en: "Night", va: "Nit" }, palette: { body: "#27272A", pupil: "#18181b", mouth: "#f4f4f5" } },
];

export const PET_COLOR_IDS = PET_COLORS.map((c) => c.id) as [PetColorId, ...PetColorId[]];

export const DEFAULT_PET: PetColor = PET_COLORS[0];

/** The pet for a stored id; an unknown or missing id falls back to green. */
export function petColor(id: string | null | undefined): PetColor {
  return PET_COLORS.find((c) => c.id === id) ?? DEFAULT_PET;
}

export type PetHairId = "long" | "curly" | "bun";

export type PetHair = { id: PetHairId; name: Required<Localized> };

export const PET_HAIRS: readonly PetHair[] = [
  { id: "long", name: { es: "Larga", en: "Long", va: "Llarga" } },
  { id: "curly", name: { es: "Rizada", en: "Curly", va: "Arrissada" } },
  { id: "bun", name: { es: "Moño", en: "Bun", va: "Monyo" } },
];

export const PET_HAIR_IDS = PET_HAIRS.map((h) => h.id) as [PetHairId, ...PetHairId[]];

export type PetHairColorId = "blond" | "brown" | "black" | "ginger";

/** `fill` is the hair, `edge` its outline: the edge is what keeps blond visible on the sunflower
 *  body and ginger on tangerine. */
export type PetHairColor = { id: PetHairColorId; name: Required<Localized>; fill: string; edge: string };

export const PET_HAIR_COLORS: readonly PetHairColor[] = [
  { id: "blond", name: { es: "Rubio", en: "Blond", va: "Ros" }, fill: "#F5DC8A", edge: "#A16207" },
  { id: "brown", name: { es: "Castaño", en: "Brown", va: "Castany" }, fill: "#7C4A2D", edge: "#3F2212" },
  // The edge is lifted, not darker: a #000 edge vanishes on the dark dashboard (#18181b), where
  // black hair outside the body (long hair's sides, the bun, the outer curls) needs an outline.
  { id: "black", name: { es: "Negro", en: "Black", va: "Negre" }, fill: "#18181B", edge: "#52525B" },
  { id: "ginger", name: { es: "Pelirrojo", en: "Ginger", va: "Roig" }, fill: "#C2410C", edge: "#7C2D12" },
];

export const PET_HAIR_COLOR_IDS = PET_HAIR_COLORS.map((c) => c.id) as [PetHairColorId, ...PetHairColorId[]];

/** The one pairing override: black hair on the night body is painted dark grey with a lighter
 *  edge, or it would vanish into both the night body (#27272A) and the dark dashboard (#18181b). */
const BLACK_ON_NIGHT = { fill: "#3F3F46", edge: "#71717A" } as const;

/** Hair paint for a hair colour on a body colour. */
export function hairPaint(hairColor: PetHairColorId, body: PetColorId): { fill: string; edge: string } {
  const c = PET_HAIR_COLORS.find((h) => h.id === hairColor) ?? PET_HAIR_COLORS[0];
  if (c.id === "black" && body === "night") return { ...BLACK_ON_NIGHT };
  return { fill: c.fill, edge: c.edge };
}

export type PetGlassesId = "round" | "square";

export type PetGlasses = { id: PetGlassesId; name: Required<Localized> };

export const PET_GLASSES: readonly PetGlasses[] = [
  { id: "round", name: { es: "Redondas", en: "Round", va: "Redones" } },
  { id: "square", name: { es: "Cuadradas", en: "Square", va: "Quadrades" } },
];

export const PET_GLASSES_IDS = PET_GLASSES.map((g) => g.id) as [PetGlassesId, ...PetGlassesId[]];

/** A pet's whole look. `hair` and `hairColor` are both set or both absent, as in the backend. */
export type PetLook = {
  color: PetColorId;
  hair?: PetHairId;
  hairColor?: PetHairColorId;
  glasses?: PetGlassesId;
};

/** The pet fields of a bot response. */
export type PetLookFields = {
  avatarMascot?: string | null;
  avatarHair?: string | null;
  avatarHairColor?: string | null;
  avatarGlasses?: string | null;
};

function pick<T extends string>(ids: readonly T[], id: string | null | undefined): T | undefined {
  return ids.find((x) => x === id);
}

/** The look stored on a bot, or null when the avatar is not a pet. An unknown accessory id is
 *  dropped (and hair without a hair colour, or the reverse, together) rather than failing. */
export function lookOf(bot: PetLookFields): PetLook | null {
  if (!bot.avatarMascot) return null;
  const hair = pick(PET_HAIR_IDS, bot.avatarHair);
  const hairColor = pick(PET_HAIR_COLOR_IDS, bot.avatarHairColor);
  const glasses = pick(PET_GLASSES_IDS, bot.avatarGlasses);
  return {
    color: petColor(bot.avatarMascot).id,
    ...(hair && hairColor ? { hair, hairColor } : {}),
    ...(glasses ? { glasses } : {}),
  };
}

/** What `AssistantMascot` needs to draw a look. */
export function mascotPropsOf(look: PetLook) {
  return {
    palette: petColor(look.color).palette,
    hair: look.hair,
    hairColor: look.hair && look.hairColor ? hairPaint(look.hairColor, look.color) : undefined,
    glasses: look.glasses,
  };
}
