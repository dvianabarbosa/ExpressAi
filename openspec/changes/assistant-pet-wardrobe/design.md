# Design

## Context

Today a pet avatar is one colour id. The frontend draws it with `AssistantMascot`, using the
palettes in `frontend/lib/assistant-pets.ts`. The backend validates the id with the
`AssistantPetColor` enum and stores it in `bots.avatar_mascot` (V126). `Bot.choosePet(color, jpeg)`
stores the id and a 512 px JPEG that the browser renders from the live SVG (`AvatarField`'s
`petSvgToJpegDataUrl`). `Bot.changeAvatar` is the single path for every non-pet avatar write
(upload, URL, removal, WhatsApp import), and it clears the pet. `BotAvatar` draws the live pet
from `avatarMascot` in about 9 dashboard callers. `BotSimulator` has its own colour picker built
from the same list.

The shapes and the headroom were worked out in an interactive mockup during exploration (private
canvas "Assistant pet wardrobe: hair and glasses"). That mockup also had tuft, quiff, browline,
half-moon and "pet shade", which were cut for this change.

## Goals / Non-Goals

**Goals:**
- One `PetLook` (colour + hair + hair colour + glasses), modelled the same way in Java and in
  TypeScript, and saved and cleared as a unit.
- Add the accessories as SVG layers in the one `AssistantMascot` component, so the landing page,
  the dashboard and the JPEG render all draw them the same way.
- Additive API and schema: old clients and old rows keep working, with no backfill.

**Non-Goals:**
- A generic accessory or slot model. Each category is its own field.
- Server-side rendering of the pet. The browser still renders the JPEG.
- Any change to how `avatar_url` is read (WhatsApp push, `<img>` fallbacks).

## Decisions

### 1. Three nullable columns plus three enums (not JSONB, not a packed string)
V131 adds `avatar_hair`, `avatar_hair_color` and `avatar_glasses` (`VARCHAR(16)`, NULL = none) to
`bots`. As in V126, there is no CHECK constraint: the enums are the validation, so adding a style
later needs no migration.

The enums are `AssistantPetHair {LONG, CURLY, BUN}`, `AssistantPetHairColor {BLOND, BROWN, BLACK,
GINGER}` and `AssistantPetGlasses {ROUND, SQUARE}`. Each has `id()` / `fromId()` like
`AssistantPetColor`, and a `*Test` that pins its list in the frontend's order.

*Alternatives considered:*
- A JSONB `avatar_look`: one column, but a new storage pattern, and `isXxx()`-on-JSONB-record
  gotchas already bit this repo.
- Packing everything into `avatar_mascot` (`sky/long/blond/round`): that would break V126's column
  width and every reader of the colour id.

### 2. `PetLook` value object in the domain; the Bot holds one
`record PetLook(AssistantPetColor color, AssistantPetHair hair, AssistantPetHairColor hairColor,
AssistantPetGlasses glasses)`:
- `color` is required.
- `hair` and `hairColor` are both null or both set. Anything else throws
  `IllegalArgumentException`, which the web layer maps to 400.
- `glasses` may be null.
- `PetLook.plain(color)` builds the pre-change look.

The `Bot` entity changes:
- `avatarPet` (`AssistantPetColor`) becomes `avatarLook` (`PetLook`).
- `choosePet(PetLook, jpeg, now)` replaces the look as a whole.
- `changeAvatar` nulls the whole look, so the "one place that drops a pet" rule is kept.
- `restoreAvatarPet` takes a `PetLook`.
- `avatarPet()` stays, as a delegate returning `Optional<AssistantPetColor>`, so readers that only
  need the colour are untouched. A new `avatarLook()` returns `Optional<PetLook>`.

*Alternative considered:* four loose fields on `Bot`. That would put the hair/hair-colour pairing
rule in every caller instead of in one constructor.

### 3. API: three flat optional fields, and only beside `avatarMascot`
`CreateBotRequest`, `UpdateBotRequest` and `BotResponse` gain `avatarHair`, `avatarHairColor` and
`avatarGlasses` (wire ids in lower case, `null` = none).

`BotController` builds a `PetLook` only when `avatarMascot` is set. The three fields are then read
as the full look: absent means none. That is "saved as a whole" from the spec.

Accessory fields sent *without* `avatarMascot` are refused with 400, rather than silently ignored.
A client that sends them that way has a bug.

The update command's `avatarPet` becomes `Patch<PetLook>`. `CreateBotUseCase.DraftCommand` takes a
`PetLook`.

### 4. Frontend model: `PetLook` type plus shared lists in `assistant-pets.ts`
The new lists are `PET_HAIRS`, `PET_HAIR_COLORS` and `PET_GLASSES`. Each entry has an `id` and a
`Localized` name (en/es/va):
- Hair colours also carry `fill` and `edge`.
- `PET_*_IDS` tuples feed zod enums in `lib/validations.ts`, the same way `PET_COLOR_IDS` does.

`type PetLook = { color: PetColorId; hair?: PetHairId; hairColor?: PetHairColorId; glasses?:
PetGlassesId }`. A helper `lookOf(bot)` builds it from a bot response, or returns `null` when there
is no pet.

`BotAvatar` swaps the `avatarMascot` prop for `pet?: PetLook | null`, and the ~9 callers pass
`lookOf(bot)`. That's one mechanical edit per caller, and the next accessory field won't touch the
callers again.

`AvatarValue` gains `avatarHair`, `avatarHairColor` and `avatarGlasses`:
- Any change to the look sets `avatarUrl: ""`, the existing "render owed" marker.
- The render effect's dependencies become all four look fields plus `avatarUrl`.

### 5. Drawing: layers in `AssistantMascot`, geometry from the mockup
`AssistantMascot` gains optional `hair`, `hairColor` and `glasses` props. Layer order, back to
front:

`shadow → long-hair back → body → long-hair fringe / curly / bun → eyes → nose & smile → glasses`

The geometry is the mockup's (eye centres (92,92) r19 and (150,89) r21):
- **Hair stays above y≈60 or outside the eyes.** The long-hair back layer is drawn behind the body
  and hangs down both sides, ending above the bubble tail. The fringe stops above the eyes.
- **Glasses are clear-lens frames** (`fill="none"`) that sit outside the white of each eye.
- **Glasses are a sibling of `.mascot-eyes`, never a child**, so the blink's `scaleY` does not
  squash them. The eye-follow keeps moving the pupils behind the lenses.
- **Frame colour is `palette.mouth`.** That's the ink already chosen to contrast with each body,
  and it's light on night, so glasses need no new token.
- **Hair is filled with `fill` and stroked (3 units) with `edge`.** The edge is what separates
  blond from sunflower and ginger from tangerine.
- **Black hair on the night body gets a lighter edge** (zinc-500 range), chosen in
  `assistant-pets.ts`, so it does not disappear. It's the one pairing override.

### 6. Fixed headroom: viewBox `0 -34 240 266` for every pet
The viewBox stays 240 wide and gains 34 units on top. Width-sized pets (landing hero, simulator)
keep their body size and gain space above. Square boxes (`BotAvatar`) draw the body about 13%
smaller. The tallest layer, the bun, tops out at about y −32.

The eye-follow maths changes from `box.top + eye.cy * scale` to `box.top + (eye.cy + 34) * scale`,
using a single `VIEW_TOP = -34` constant. `petSvgToJpegDataUrl` already reads the viewBox's width
and height and fits `max(w, h)` at 80% of 512 px, so the render needs no change. The circular crop
keeps the top-centre hair.

*Alternative considered:* headroom only when the pet has hair. Rejected because the body size
would jump when hair is toggled, and haired pets would look smaller in lists.

### 7. Landing simulator
`BotSimulator` keeps its own local state and gains three fieldsets under the colour swatches,
built from the shared lists:
- **Hair:** pills.
- **Hair colour:** swatches, shown only when a hairstyle is chosen.
- **Glasses:** pills.

The simulator's copy object gains the en/es/va labels. Nothing is sent to signup.

## Risks / Trade-offs

- **[Thin shapes vanish at 28–32 px]** (the owner-thread and test-chat avatars are `w-7`). →
  Frames are 6 units wide and hair has solid fills. The apply walk-through checks every
  hair × glasses pairing at `w-7` on the light and the dark dashboard.
- **[Combinations not seen together]** 7 colours × (1 + 3 × 4) hair choices × 3 glasses choices =
  273 looks. → The pairings at risk are known (same-hue hair and body, black on night). The
  mockup grid shows all of them, and the edge stroke plus the night override cover them.
- **[Square avatar boxes shrink about 13%]** → Accepted in exchange for equal body sizes. Revisit
  only if the list avatars read too small.
- **[Frontend and backend lists drift]** → The same mitigation as colours: the enum pin tests,
  plus a CLAUDE.md line naming both places.
- **[The change can't be archived on its own]** The delta MODIFIES `assistant-appearance`, which is
  only in the unarchived `assistant-first-dashboard`. → Archive that change first (task 1).

## Migration Plan

1. Deploy the backend with V131. The columns are nullable, existing rows read as "no hair, no
   glasses", and the old frontend keeps working because the new fields are optional.
2. Deploy the frontend with the pickers and the headroom.

**Rollback:** redeploy the previous frontend. The extra columns are ignored by the old backend if
that is rolled back too. A stored JPEG with hair still shows correctly everywhere it's read, since
readers only see `avatar_url`. Nothing needs to be dropped.
