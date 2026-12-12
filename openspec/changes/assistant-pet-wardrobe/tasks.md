# Tasks

**Backend:** refresh the installed jars before trusting a per-module test run:
`mvn -q -DskipTests install -pl core-domain,core-application,adapter-persistence,adapter-external`.
When selecting tests, separate them with commas and add
`-Dsurefire.failIfNoSpecifiedTests=false`; the `A+B` form runs nothing.

**Frontend:** run `npx tsc --noEmit`, `npm run lint` and `npm run build` in `frontend/`, plus the
browser checks named below against `npm run dev`.

## 1. Baseline spec

- [x] 1.1 Archive the completed `assistant-first-dashboard` change so `openspec/specs/assistant-appearance/spec.md` exists. Verify that `openspec validate assistant-pet-wardrobe` no longer reports "target spec does not exist" for `assistant-appearance`.

## 2. Domain: accessory enums and `PetLook`

- [x] 2.1 Add the enums `AssistantPetHair` (`long, curly, bun`), `AssistantPetHairColor` (`blond, brown, black, ginger`) and `AssistantPetGlasses` (`round, square`) next to `AssistantPetColor`, with the same `id()` / `fromId()` behaviour. Verify with one pin test per enum that checks the exact id list in order and rejects an unknown id (`mohawk`, `green`, `aviator`).
- [x] 2.2 Add the `PetLook` record. `color` is required, `hair` and `hairColor` must be both set or both null, and `glasses` may be null; add `PetLook.plain(color)`. Verify with unit tests: hair without hair colour throws, hair colour without hair throws, glasses alone is valid, and `plain` has no accessories.
- [x] 2.3 In `Bot`, replace `avatarPet` with `avatarLook` (`PetLook`):
  - `choosePet(PetLook, jpeg, now)` replaces the look.
  - `changeAvatar` clears the whole look.
  - `restoreAvatarPet` takes a `PetLook`.
  - `avatarPet()` delegates to the look's colour.
  - Add `avatarLook()`.

  Verify by updating `BotAvatarPetTest`: pet with hair and glasses → photo → pet again shows no accessories; removal and WhatsApp import clear the look; choosing a look without glasses drops earlier glasses.

## 3. Persistence

- [x] 3.1 Add `V131__bots_avatar_accessories.sql` with nullable `VARCHAR(16)` columns `avatar_hair`, `avatar_hair_color` and `avatar_glasses`, and no CHECK constraint (comment why, as V126 does). Map the columns in `BotJpaEntity` and `BotRepositoryAdapter`. Verify by extending `BotAvatarPetIT` to round-trip a plain pet, a pet with long blond hair and round glasses, and a photo (all three columns null).

## 4. Application and API

- [x] 4.1 Change `UpdateBotSettingsUseCase.Command.avatarPet` to `Patch<PetLook>` and `CreateBotUseCase.DraftCommand` to take a `PetLook`, and update `UpdateBotSettingsService` and `CreateBotService`. Verify by updating `UpdateBotSettingsPetTest` to cover: saving a look with accessories, and a later look without them replacing it.
- [x] 4.2 Add `avatarHair`, `avatarHairColor` and `avatarGlasses` to `CreateBotRequest`, `UpdateBotRequest` and `BotResponse`. In `BotController`, build a `PetLook` only when `avatarMascot` is set, and return 400 for accessory fields sent without it, for unknown ids, and for a hair/hair-colour mismatch. Verify with `BotControllerTest` cases for each of those 400s, a valid full look on create and on update, and the response echoing all four fields.

## 5. Shared pet model and drawing (frontend)

- [x] 5.1 In `lib/assistant-pets.ts`:
  - Add `PET_HAIRS`, `PET_HAIR_COLORS` (each with `fill`, `edge` and en/es/va names) and `PET_GLASSES`, in the same order as the backend enums.
  - Add their `*_IDS` tuples, the `PetLook` type and `lookOf(bot)`.
  - Add the black-on-night edge override.
  - Update the header comment to name the three new Java enums.

  Verify with `npx tsc --noEmit`.
- [x] 5.2 In `AssistantMascot`:
  - Add the optional `hair`, `hairColor` and `glasses` props and the layers in design §5 order, with the mockup geometry, glasses outside `.mascot-eyes`, and frames in `palette.mouth`.
  - Switch to viewBox `0 -34 240 266`, and change the eye-follow maths to use `VIEW_TOP`.

  Verify in the browser:
  - On the landing hero, the pupils still track the pointer exactly.
  - With glasses on, a blink does not squash the frames.
  - Under emulated reduced motion, nothing moves.
- [x] 5.3 In `BotAvatar`, swap `avatarMascot` for `pet?: PetLook | null`, and update every caller (`app/dashboard/page.tsx`, `bots/page.tsx`, `bots/[id]/page.tsx`, `AssistantPanel`, `TestChatPanel`, `OwnerThreadPanel`) to pass `lookOf(bot)`. Add the three fields to each page's bot type. Verify:
  - `npx tsc --noEmit` passes.
  - `grep -rn "avatarMascot=" frontend/app` returns nothing.
  - In the browser, a legacy bot with no avatar still shows the green pet.

## 6. Pickers and save path (frontend)

- [x] 6.1 Add `avatarHair`, `avatarHairColor` and `avatarGlasses` to the bot schemas in `lib/validations.ts` (zod enums from the `*_IDS` tuples), and pass them through `app/api/bots/route.ts` and the bot update proxy. Verify that `npx tsc --noEmit` passes, and that a request with `avatarHair: "mohawk"` gets a 400 from the proxy before reaching the backend.
- [x] 6.2 In `AvatarField`:
  - Extend `AvatarValue` with the three fields.
  - Add the Hair pills, the Hair colour swatches (shown only when a hairstyle is chosen, defaulting to blond when one is first picked), and the Glasses pills.
  - Clear `avatarUrl` on any look change, and key the render effect on the whole look.
  - Wire the new-bot and settings pages (choosing a photo clears the three fields locally too).
  - Add the en/es/va labels to `lib/translations.ts`.

  Verify in the browser by saving the sky pet with long blond hair and round glasses in settings, then reloading:
  - The same look is shown.
  - The stored `avatarUrl` JPEG decodes at 512×512 with the whole bun or hair inside the frame (repeat with the bun).
  - Switching to a photo and back to a pet shows no accessories.
  - Browser-verified in a throwaway harness: each look change redraws a 512×512 JPEG with the whole hair inside the frame (long blond + round glasses on sky, bun on tangerine); photo → remove → pet again shows no accessories; hair "None" removes the hair-colour row. The settings-page save + reload against a live backend is owed to the prod walk-through (no authenticated session locally); the wire format is covered by `BotControllerTest` and `BotAvatarPetIT`.
- [x] 6.3 In `BotSimulator`, add the Hair, Hair colour (only when hair is chosen) and Glasses pickers from the shared lists, with en/es/va copy. Adjust the hero spacing in `HomeClient.tsx` for the headroom. Verify in the browser at 390 px and 1280 px wide, in es, en and va:
  - The pickers wrap cleanly.
  - The hero pet sits where it did before.
  - The simulator's chat header pet shows the look.

## 7. Integration check and docs

- [x] 7.1 Walk through the whole set in the browser, and record any shape fixes in the code:
  - Every hairstyle × glasses pairing at `w-7`, `w-12` and `w-16`, on the light and dark dashboard, in sunflower, tangerine and night.
  - Black hair on night.
  - Blond on sunflower.
  - Ginger on tangerine.
- [x] 7.2 Check the WhatsApp push with a pet wearing hair through the unchanged push path. If no non-coexistence test number is available, confirm the stored JPEG decodes at 512×512, and record in this task that the live push is owed.
  - Done: the stored JPEG decodes at 512×512 for a pet with hair and glasses (harness check, task 6.2). The live WhatsApp push through the unchanged path is owed: no non-coexistence test number is available locally.
- [x] 7.3 Update the "Pet avatar" paragraph of `CLAUDE.md` to name the three new lists and enums that must change together, V131, and that `changeAvatar` clears the whole look. Verify with `git diff CLAUDE.md`, where only that paragraph changes.
- [x] 7.4 Run the full checks. Verify that `openspec validate assistant-pet-wardrobe --strict` passes, the backend tests from groups 2–4 pass on fresh jars, and the frontend `tsc`, `lint` and `build` are green.

## Workflow follow-up

- Deploy the backend (V131) before the frontend, following the operator's home-server runbook (private).
- Archive the change after the prod walk-through.
