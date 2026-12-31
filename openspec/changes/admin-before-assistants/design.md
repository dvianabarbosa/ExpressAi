# Design

## D1. One rule, in the server
`CreateBotService` refuses with `manager_link_required` while `ManagerNumber.needsLink` holds, so every caller gets it. An account that still waits for a manager number is refused too: the operator must keep a free number, or new customers cannot start.

## D2. The number is told, then proved
The number typed in the chat is a wish. It is stored as the business phone of the new assistant and shown in the connection dialog. Only Meta's sign-up attaches a number, and the server checks that Meta shared it.

## D3. Coexistence cannot run inside a chat
Meta requires its own window, the owner's Facebook login and the WhatsApp Business app on that phone. The most the admin assistant can do is open that step: `/dashboard/bots/{id}?connect=whatsapp`.

## D4. No MCP server
The admin assistant runs in the same process as the services it uses, and already has the dashboard's actions as typed tools with ownership checks and the owner's approval. MCP would add a network hop and a second place to enforce both. It becomes useful if an outside client must drive an account.
