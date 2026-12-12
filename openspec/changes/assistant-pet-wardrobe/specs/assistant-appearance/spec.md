# Spec Delta

## ADDED Requirements

### Requirement: Optional hair from a fixed set
A pet MAY have one hairstyle from a fixed set: long, curly, bun. A pet with no hairstyle SHALL be drawn bald, as before this change. The landing simulator and the dashboard SHALL offer the same set from one shared definition. The server SHALL reject any other hairstyle value.

#### Scenario: Unknown hairstyle rejected
- **WHEN** a client creates or updates an assistant with the sky pet and hairstyle "mohawk"
- **THEN** the request fails with a validation error and the assistant is unchanged

#### Scenario: Existing pet keeps its look
- **WHEN** an owner opens an assistant whose pet was chosen before this change
- **THEN** the pet is shown in its colour with no hair and no glasses

### Requirement: Hair colour chosen independently of the body
A pet with a hairstyle SHALL have exactly one hair colour from a fixed set: blond, brown, black, ginger. The hair colour SHALL NOT depend on the body colour. The server SHALL reject a hair colour outside the set, a hair colour without a hairstyle, and a hairstyle without a hair colour.

#### Scenario: Blond long hair on a sky pet
- **WHEN** an owner saves the sky pet with long hair in blond
- **THEN** the pet is drawn with a sky body and blond long hair

#### Scenario: Hair colour without a hairstyle
- **WHEN** a client saves a pet with hair colour "blond" and no hairstyle
- **THEN** the request fails with a validation error and the assistant is unchanged

#### Scenario: Hairstyle without a hair colour
- **WHEN** a client saves a pet with hairstyle "curly" and no hair colour
- **THEN** the request fails with a validation error and the assistant is unchanged

### Requirement: Hair stays visible on every body colour
Every combination of body colour and hair colour SHALL draw the hair distinguishable from the body, including blond on sunflower, ginger on tangerine and black on night.

#### Scenario: Blond hair on the sunflower pet
- **WHEN** an owner chooses the sunflower pet with curly blond hair
- **THEN** the outline of the hair is visible against the yellow body at list size

### Requirement: Optional glasses from a fixed set
A pet MAY wear one pair of glasses from a fixed set: round, square. A pet with no glasses SHALL be drawn without them. The landing simulator and the dashboard SHALL offer the same set from one shared definition. The server SHALL reject any other glasses value.

#### Scenario: Unknown glasses rejected
- **WHEN** a client saves a pet with glasses "aviator"
- **THEN** the request fails with a validation error and the assistant is unchanged

#### Scenario: Glasses on the night pet
- **WHEN** an owner chooses the night pet with round glasses
- **THEN** the frames are drawn in a light tone that is visible on the dark body

### Requirement: Eyes always visible
No hairstyle or pair of glasses SHALL cover either eye. Lenses SHALL be clear. Where the dashboard animates the pet, the eyes SHALL keep blinking and following the pointer with hair and glasses on, and the glasses SHALL NOT change shape during a blink.

#### Scenario: Eye-follow behind glasses
- **WHEN** an owner moves the pointer across the assistant page of a pet wearing square glasses
- **THEN** the pupils follow the pointer and stay visible through the lenses

### Requirement: Same body size with or without hair
A pet SHALL be drawn at the same body size and position whether or not it has hair, so that pets in a list line up.

#### Scenario: Mixed list
- **WHEN** an owner's assistant list shows one pet with bun hair and one with no hair
- **THEN** both bodies have the same size and the same baseline in their avatar boxes

### Requirement: The pet look is saved as a whole
Colour, hairstyle, hair colour and glasses SHALL be saved together as one pet look. Saving a pet SHALL replace all four. A hairstyle or glasses value left out of a save means none.

#### Scenario: Removing glasses
- **WHEN** an assistant with the lilac pet and round glasses is saved with the lilac pet and no glasses
- **THEN** the pet is shown without glasses

#### Scenario: Landing pick is not carried to signup
- **WHEN** a visitor builds a coral pet with curly hair on the landing simulator and then signs up
- **THEN** the creation form starts with its usual default pet, as it does today

### Requirement: The stored image shows the whole look
The square raster image stored for a pet appearance SHALL show the pet's hair and glasses as they are drawn in the dashboard, with no part cut off. WhatsApp's circular crop SHALL NOT cut off the hair.

#### Scenario: Push a pet with hair to WhatsApp
- **WHEN** an owner with a connected, non-coexistence WhatsApp number and the green pet with bun hair pushes the avatar to WhatsApp
- **THEN** the WhatsApp profile photo shows the green pet with its whole bun inside the circle

## MODIFIED Requirements

### Requirement: Pet or photo, never both
An assistant's appearance SHALL be either a pet look (a colour, with optional hair and glasses) or an uploaded/linked image. Choosing a pet SHALL replace any photo. Uploading or linking a photo, importing the WhatsApp profile photo, or removing the avatar SHALL clear the whole pet look: colour, hairstyle, hair colour and glasses.

#### Scenario: Switch from photo to pet
- **WHEN** an assistant with an uploaded photo is saved with the lilac pet
- **THEN** the assistant shows the lilac pet and the photo is no longer shown anywhere

#### Scenario: Switch from pet to photo
- **WHEN** an assistant with the sky pet is saved with an uploaded photo
- **THEN** the assistant shows the photo and its pet colour is cleared

#### Scenario: Photo clears hair and glasses
- **WHEN** an assistant with the coral pet, long ginger hair and square glasses is saved with an uploaded photo, and the owner later chooses the coral pet again
- **THEN** the coral pet is shown with no hair and no glasses
