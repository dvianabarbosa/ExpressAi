# Proposal

## Why

The pet avatar (from `assistant-first-dashboard`) lets an owner choose only a colour, so in a
list every assistant is the same blob in one of seven tints. Letting the owner add a hairstyle with
a hair colour, and glasses, makes the assistant feel like *theirs* at almost no cost. This holds on
the landing simulator, where a visitor first builds one, and in the dashboard, where they keep it.
Both surfaces already share one pet definition and one picker pattern, and the stored JPEG render
already carries whatever the pet looks like to WhatsApp. That makes this a small change now.

## What Changes

- **New: hair for the pet.** A small, fixed set of styles: long, curly, bun. The default is none.
- **New: hair colour**, chosen separately from the body colour: blond, brown, black, ginger. It
  applies only when a hairstyle is chosen. Each hair colour has a darker edge so hair stays
  visible on every body colour (for example blond hair on the sunflower pet).
- **New: glasses for the pet.** Round or square. The default is none.
- **Eyes always stay visible.** No option covers the eyes. Hair stays above them or falls outside
  them, and lenses are clear.
- **One pet look, saved as a whole.** Colour, hair, hair colour and glasses are stored together.
  Choosing a photo, linking a URL, removing the avatar, or importing the WhatsApp photo clears all
  four, the same way it clears the colour today.
- **The landing simulator** gets the same three pickers as the dashboard, from the same shared
  list. As today, a choice made on the landing page is not carried into signup.
- **The pet's box gains fixed headroom** above the head, so a pet with hair and a pet without hair
  draw at the same body size. In the square avatar boxes of the dashboard, every pet draws about
  13% smaller. On the landing page, where the pet's width sets its size, the pet keeps its size and
  gains space above it, so the hero's spacing is adjusted.
- The server rejects any hair, hair colour or glasses value outside the fixed lists. It also
  rejects a hair colour sent without a hairstyle, and a hairstyle sent without a hair colour.

Not in this change: other accessory types (hats, bows, seasonal items); a growing accessory
catalogue or a generic "accessory slots" model; sunglasses or anything else that hides the eyes;
carrying the landing choice into signup; new body shapes; animating hair or glasses.

Assumption: the user asked for "just small options". The exact set (long, curly and bun hair;
blond, brown, black and ginger hair colour; round and square glasses) is the cut proposed during
exploration and can change before apply.

## Capabilities

### New Capabilities
<!-- None. -->

### Modified Capabilities
- `assistant-appearance`: the pet gains optional hair (style plus colour) and glasses from fixed
  sets, saved together with its colour as one look. "Pet or photo, never both" now clears the whole
  look. Every option keeps both eyes visible. The stored render and the WhatsApp push include the
  hair and glasses. This capability is defined by the completed but unarchived change
  `assistant-first-dashboard`, which must be archived first so this delta applies to
  `openspec/specs/assistant-appearance/`.

## Impact

- **Frontend**:
  - `lib/assistant-pets.ts`: the hair, hair-colour and glasses lists, and a `PetLook` type.
  - `components/landing/AssistantMascot.tsx`: the hair and glasses layers, a viewBox with headroom,
    and the eye-follow maths for the new viewBox.
  - `components/BotAvatar.tsx` and its callers in `app/dashboard/**`: take the whole look instead
    of a single colour id.
  - `components/AvatarField.tsx`: the pickers, and a JPEG re-render when any part of the look
    changes.
  - `components/landing/BotSimulator.tsx`: the pickers.
  - `app/_home/HomeClient.tsx`: the hero's spacing.
  - `lib/validations.ts`, `app/api/bots/route.ts` and the bot update proxy: validation and
    pass-through.
  - `lib/translations.ts` and the simulator's copy: en, es, va.
- **Backend**:
  - New migration V131: `bots.avatar_hair`, `bots.avatar_hair_color`, `bots.avatar_glasses`.
  - New enums alongside `AssistantPetColor`, each with a test that pins its list.
  - A `PetLook` value object.
  - `Bot.choosePet` / `changeAvatar` / `restoreAvatarPet`.
  - `CreateBotUseCase` / `UpdateBotSettingsUseCase` commands.
  - `BotController`, `BotDtos` (`CreateBotRequest`, `UpdateBotRequest`, `BotResponse`).
  - `BotJpaEntity` and `BotRepositoryAdapter`.
- **API**: three optional fields on bot create, update and response: `avatarHair`,
  `avatarHairColor`, `avatarGlasses`. The change is additive, and older clients keep working.
- **Docs**: the "Pet avatar" note in `CLAUDE.md` names the new lists that must stay in step.
