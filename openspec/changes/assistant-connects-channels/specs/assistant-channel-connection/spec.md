# Spec Delta

## Purpose

Lets an owner put their assistant to work on a customer channel through the assistant itself: by
a card the assistant posts, by asking it, or by dragging its pet onto the channel, all leading to
the same connection flow that only the owner can finish.

## ADDED Requirements

### Requirement: Channels the assistant can connect
The assistant SHALL offer to connect WhatsApp and Instagram only. Website chat and voice calls SHALL keep their existing settings and SHALL NOT be offered through the assistant's cards, its offer tool or dragging.

#### Scenario: Owner asks for website chat
- **WHEN** the owner asks the assistant in the owner thread to connect website chat
- **THEN** no connect card is posted, and the assistant points the owner to the existing setting

### Requirement: Connect cards in the owner thread
An assistant message in the owner thread SHALL be able to carry a connect card for WhatsApp or Instagram. The card SHALL state which channel it connects and SHALL offer one action that opens that channel's connection flow. Opening the card SHALL change nothing until the owner completes the flow.

#### Scenario: Owner clicks a WhatsApp card
- **WHEN** the owner clicks Connect on a WhatsApp card for an assistant without WhatsApp
- **THEN** the WhatsApp connection flow opens, and nothing is stored or connected until the owner finishes it

### Requirement: Card state comes from the channel
A connect card SHALL show the live connection state of its channel, not a state of its own. While the channel is connected the card SHALL show it as done and offer no action. A card SHALL never expire.

#### Scenario: Connected elsewhere
- **WHEN** the owner connects WhatsApp from the channel card in the page, and an older WhatsApp card is in the owner thread
- **THEN** the older card shows WhatsApp as connected and offers no action

#### Scenario: Disconnected later
- **WHEN** WhatsApp is disconnected after its card showed it as done
- **THEN** the card offers Connect again

### Requirement: Only the owner finishes a connection
Connecting a channel SHALL require the owner to complete the channel provider's own sign-in in the browser. The assistant SHALL NOT connect, disconnect or change a channel by itself, and SHALL NOT state that a channel is connected unless the platform reports it connected.

#### Scenario: Owner says it is done
- **WHEN** the owner writes "done, I connected it" but WhatsApp is not connected
- **THEN** the assistant does not confirm the connection and offers the WhatsApp card again

### Requirement: The assistant knows its channels
On every owner turn the assistant SHALL know which of WhatsApp, Instagram, website chat and voice calls are connected or enabled for it.

#### Scenario: Asked about channels
- **WHEN** the owner asks "where are you working right now?" and only Instagram is connected
- **THEN** the assistant answers that it works on Instagram and is not on WhatsApp yet

### Requirement: The assistant offers a connection when asked
When the owner asks the assistant to connect, take over or work on WhatsApp or Instagram and that channel is not connected, the assistant SHALL post a connect card for it. It SHALL NOT post a card for a channel that is already connected.

#### Scenario: Take over my WhatsApp
- **WHEN** the owner writes "take over my WhatsApp" and WhatsApp is not connected
- **THEN** the assistant replies with a WhatsApp connect card

#### Scenario: Already connected
- **WHEN** the owner asks to connect Instagram and Instagram is already connected
- **THEN** the assistant says it already works on Instagram and posts no card

### Requirement: Drag the pet onto a channel
On the assistant page the owner SHALL be able to drag the assistant's pet onto the WhatsApp or Instagram channel card to open that channel's connection flow, with a mouse or with touch. Dropping onto a connected channel, or anywhere else, SHALL do nothing.

#### Scenario: Drop on WhatsApp
- **WHEN** the owner drags the pet onto the WhatsApp channel card of an assistant without WhatsApp
- **THEN** the WhatsApp connection flow opens

#### Scenario: Drop on a connected channel
- **WHEN** the owner drops the pet onto the Instagram card while Instagram is connected
- **THEN** nothing opens and nothing changes

### Requirement: Every drag has a tap equivalent
Each connection that dragging opens SHALL also open from a single tap or click and from the keyboard. Dragging SHALL never be the only way to connect a channel.

#### Scenario: Keyboard only
- **WHEN** an owner who uses only the keyboard wants to connect WhatsApp
- **THEN** they can reach the WhatsApp Connect button and open the same flow without dragging

### Requirement: One connection flow per channel
The owner-thread card, dragging the pet and the channel card's Connect button SHALL open the same connection flow for a channel, with the same checks before it starts and the same result.

#### Scenario: Same preflight
- **WHEN** the owner starts connecting WhatsApp from the owner-thread card
- **THEN** the same preflight check appears as when they click Connect on the WhatsApp channel card

### Requirement: The assistant announces a new channel
When WhatsApp or Instagram becomes connected, the assistant SHALL post one fixed message to the owner thread saying it now works on that channel. Posting it SHALL make no model call.

#### Scenario: WhatsApp connected
- **WHEN** the owner finishes connecting WhatsApp
- **THEN** the owner thread shows a message from the assistant that it now answers on WhatsApp, and any WhatsApp card shows as done

#### Scenario: Connection fails
- **WHEN** the owner abandons or fails the WhatsApp connection flow
- **THEN** no announcement is posted
