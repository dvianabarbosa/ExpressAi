# assistant-appearance Specification

## Purpose
Defines an assistant's visual identity: the ExpressAi pet in an owner-chosen colour or an
uploaded photo, how that choice is stored, shown in the dashboard and carried to WhatsApp.

## Requirements

### Requirement: Fixed pet colour set
The pet colour SHALL be one of a fixed set: green, sky, sunflower, coral, lilac, tangerine, night. These are the same colours, and the same body and ink tones, as the landing page simulator. Both surfaces SHALL use one shared definition. The server SHALL reject any other colour value.

#### Scenario: Unknown colour rejected
- **WHEN** a client creates or updates an assistant with pet colour "magenta"
- **THEN** the request fails with a validation error and the assistant is unchanged

#### Scenario: Landing and dashboard agree
- **WHEN** an owner picks "coral" in the dashboard
- **THEN** the pet is drawn with the same body and ink colours the landing simulator uses for "coral"

### Requirement: Pet or photo, never both
An assistant's appearance SHALL be either a pet in one colour or an uploaded/linked image. Choosing a pet SHALL replace any photo. Uploading or linking a photo SHALL clear the pet choice. Removing the avatar SHALL clear both.

#### Scenario: Switch from photo to pet
- **WHEN** an assistant with an uploaded photo is saved with the lilac pet
- **THEN** the assistant shows the lilac pet and the photo is no longer shown anywhere

#### Scenario: Switch from pet to photo
- **WHEN** an assistant with the sky pet is saved with an uploaded photo
- **THEN** the assistant shows the photo and its pet colour is cleared

### Requirement: Live pet in the dashboard
Wherever the dashboard shows an assistant whose appearance is a pet, it SHALL draw the pet as vector artwork in the chosen colour, not as a raster image. Motion SHALL stop under prefers-reduced-motion. Small list sizes SHALL NOT animate.

#### Scenario: Reduced motion
- **WHEN** an owner with prefers-reduced-motion opens the assistant detail page
- **THEN** the pet is shown without floating or blinking

### Requirement: Default appearance
An assistant with neither a pet nor a photo SHALL be shown as the green pet, in place of the initial-letter placeholder. This applies to existing bots created before this change.

#### Scenario: Legacy bot without avatar
- **WHEN** an owner opens the list and one bot has no avatar
- **THEN** that bot is shown as the green pet

### Requirement: Pet avatar works wherever an image is required
When an owner saves a pet appearance, the system SHALL also store a square raster image of that pet on a solid background, at least 512x512. Every feature that needs an image avatar, including pushing the profile photo to WhatsApp, SHALL use that image with no change to its own behaviour.

#### Scenario: Push pet to WhatsApp
- **WHEN** an owner with a connected, non-coexistence WhatsApp number and the tangerine pet pushes the avatar to WhatsApp
- **THEN** the WhatsApp profile photo becomes the tangerine pet image

#### Scenario: Default pet is not pushed
- **WHEN** an owner whose assistant has neither a pet nor a photo pushes the avatar to WhatsApp
- **THEN** the push is refused exactly as it is today for an assistant with no saved avatar

### Requirement: Pet colour never becomes UI accent
The chosen pet colour SHALL appear only on the pet itself. Buttons, focus rings, navigation, chips and other dashboard controls SHALL keep the dashboard's single accent colour whatever pet colour is chosen.

#### Scenario: Coral assistant page
- **WHEN** an owner opens the detail page of an assistant with the coral pet
- **THEN** the primary buttons, focus rings and active navigation use the standard dashboard accent, and coral appears only on the pet
