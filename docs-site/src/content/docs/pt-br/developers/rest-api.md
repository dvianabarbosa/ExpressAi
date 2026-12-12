---
title: Referência da API REST
description: Endpoints públicos, autenticação, paginação, campos de recursos, mensagens, envios de templates e o relay de chat web.
translation: generated
source_hash: 5b383a01fed5d66975237e147fd647be09eceafadbfb7d5209fcff99cbd378dc
---

A API pública usa `/api/v1` no seu host de API ExpressAi. Defina `API_BASE` como essa URL base HTTPS completa e `EXPRESSAI_API_KEY` como uma chave por bot no ambiente do seu servidor. Não use o host da documentação. Todas as rotas abaixo são relativas a essa base; não há segmento de ID do bot.

## Autenticação e paginação

Envie `Authorization: Bearer xai_...` ou `X-Api-Key: xai_...`. Um token Bearer não vazio tem precedência. Todo bot tem acesso à API.

```bash
curl --fail-with-body "$API_BASE/customers?offset=0&limit=50" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY"
```

Todos os quatro endpoints de listagem aceitam `offset` e `limit` inteiros. Um `offset` ausente ou negativo vira `0`. Um `limit` ausente ou menor que um vira `50`; valores acima de `200` viram `200`. Listagens bem-sucedidas retornam `200`:

```json
{"data": [], "has_more": false, "offset": 0, "limit": 50}
```

Avance pelo `offset + limit` retornado até que `has_more` seja falso. Um offset além da contagem de resultados é retornado como a contagem de resultados. Não há parâmetros de cursor, intervalo de datas ou ordenação. As listas podem mudar durante a paginação; não trate as páginas como um snapshot transacional. IDs são strings opacas. Timestamps são strings ISO 8601; campos anuláveis podem ser `null` em JSON.

## Customers

`GET /customers` lista as conversas visíveis. `GET /customers/{id}` retorna um objeto de cliente único, não um envelope de paginação, ou `404` com corpo vazio quando ausente ou pertencente a outro bot. Um customer representa uma conversa, não uma pessoa entre canais.

| Campo | Tipo e significado |
| --- | --- |
| `id` | String; ID da conversa/cliente |
| `channel` | String; `whatsapp`, `instagram` ou `web` |
| `phone` | String ou nulo; telefone de exibição |
| `display_name` | String ou nulo; nome de usuário externo, ou então telefone de exibição; não é o nome de perfil do WhatsApp |
| `completed_order_count` | Inteiro; contagem registrada de pedidos concluídos |
| `first_order_at` | Timestamp ou nulo |
| `marketing_opt_out` | Booleano |
| `memory` | Objeto com chaves string e valores string; `{}` quando vazio |
| `created_at` | Timestamp |

```json
{"id":"customer_example","channel":"whatsapp","phone":null,"display_name":null,"completed_order_count":0,"first_order_at":null,"marketing_opt_out":false,"memory":{},"created_at":"2026-09-09T10:00:00Z"}
```

## Orders

`GET /orders` lista registros de checkout/pagamento. O parâmetro opcional `status` aceita `pending`, `completed`, `failed`, `expired` ou `refunded`, sem diferenciar maiúsculas de minúsculas e ignorando espaços em branco ao redor. Em branco significa sem filtro; valores desconhecidos retornam `400`.

| Campo | Tipo e significado |
| --- | --- |
| `id` | String; ID do pagamento |
| `status` | Um dos status em minúsculas acima |
| `customer_id` | String; ID da conversa |
| `amount_minor` | Inteiro ou nulo; menor unidade monetária |
| `currency` | String ou nulo |
| `checkout_url` | String ou nulo; URL de checkout do Stripe |
| `created_at` | Timestamp |
| `completed_at` | Timestamp ou nulo |

`completed` é o status do pagamento, não comprovante de entrega física. Este endpoint não tem contrato de criação de pedido, reembolso ou itens de linha.

## Appointments

`GET /appointments` lista registros de agendamento, não uma busca em tempo real de eventos do Google Calendar.

| Campo | Tipo e significado |
| --- | --- |
| `id` | String; ID do agendamento |
| `customer_id` | String; ID da conversa |
| `status` | `scheduled`, `reminded` ou `cancelled` |
| `appointment_at` | Timestamp |
| `summary` | String |
| `created_at` | Timestamp |

`reminded` registra o processamento do lembrete, não a presença. Não há filtro de status nem endpoint de escrita de agendamentos nesta API.

## Products

`GET /products` lê o catálogo da Meta do bot através de um cache de cinco minutos. Alterações feitas no dashboard e mudanças de estoque invalidam o cache. O ID do produto é o ID de retailer estável da Meta, não um ID de produto do Stripe.

| Campo | Tipo e significado |
| --- | --- |
| `id` | String; ID de retailer |
| `name` | String |
| `description` | String ou nulo |
| `amount_minor` | Inteiro; preço na menor unidade monetária |
| `currency` | String |
| `stock_quantity` | Inteiro ou nulo; estoque na Meta |
| `available` | Booleano |
| `image_url` | String ou nulo |
| `category` | String ou nulo |

Não há rotas públicas de escrita de produto nem rotas GET individuais para produto, pedido ou agendamento.

## Send a message

`POST /messages` aceita JSON com `customer_id` e `text` obrigatórios e não vazios. O texto é limitado a 4.096 caracteres. O cliente deve pertencer ao bot da chave. Um número de telefone ou handle do Instagram não pode substituir o ID do cliente.

```bash
curl --fail-with-body "$API_BASE/messages" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY" \
  -H "Content-Type: application/json" \
  --data '{"customer_id":"customer_example","text":"Your order is ready."}'
```

Requisições bem-sucedidas retornam `201`:

```json
{"id":"message_example","customer_id":"customer_example","text":"Your order is ready.","created_at":"2026-09-09T10:00:00Z"}
```

As mensagens seguem o canal WhatsApp ou Instagram da conversa. Envios via API não pausam o bot para transferência a um humano. Este endpoint não é uma verificação de consentimento nem um recurso de contato frio (cold-outreach): respeite as opções de recusa (opt-out) e as regras da plataforma por conta própria.

Envios de formato livre no WhatsApp exigem uma mensagem recebida do cliente nas últimas 24 horas; caso contrário, a API retorna `422` com `error: outside_messaging_window`. Fora da janela, use **Send a template** abaixo. O Instagram permanece sujeito às restrições de mensagens da Meta; esta API não fornece a mesma garantia de erro de janela local para o Instagram. Ela não pode iniciar uma conversa com um handle pesquisado. Conversas de chat web são recusadas: um visitante do site é atendido por uma pessoa, através do relay de chat web (abaixo) ou do dashboard. Este endpoint não tem chave de idempotência; verifique a conversa após um timeout ambíguo antes de tentar novamente um POST.

## Send a template

`POST /template-messages` envia um template **aprovado** do WhatsApp a partir do número do bot para qualquer número de telefone. O destinatário não precisa ser um cliente existente, e nada é registrado como conversa. Você continua responsável por ter o consentimento do destinatário.

```bash
curl --fail-with-body "$API_BASE/template-messages" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY" \
  -H "Idempotency-Key: 6f1c2b9e-0d4a-4c1e-9f57-2a8e3d1b7c40" \
  -H "Content-Type: application/json" \
  --data '{"to":"+34611222333","template":"visit_request","language":"es","body_params":["María","Tue 20/10 10:00","K7QD2M"],"quick_replies":[{"title":"Accept","payload":"accept:K7QD2M"},{"title":"Decline","payload":"decline:K7QD2M"}]}'
```

O sucesso retorna `201` com `{"id":"<WhatsApp message id>","status":"sent"}`, somente depois que a Meta aceitou a mensagem.

| Campo | Regras |
| --- | --- |
| `to` | Obrigatório; número de telefone E.164, como `+34611222333` |
| `template`, `language` | Obrigatórios; um template `APPROVED` na Conta Comercial do WhatsApp deste bot, naquele idioma |
| `body_params` | Deve corresponder exatamente ao número de variáveis do corpo do template; texto de linha única, sem quebras de linha ou tabulações |
| `quick_replies` | Opcional. Se presente, liste **todos** os botões de resposta rápida do template, em ordem, com `title` igual ao rótulo aprovado. Cada `payload` (até 256 caracteres) retorna inalterado no webhook [`message.received`](/pt-br/developers/webhooks/) |
| `button_params` | Apenas para templates de código único (**Authentication**): envie o código tanto em `body_params` quanto em `button_params`, por exemplo `["483920"]` em cada um. Exatamente um valor de até 15 caracteres, igual ao código do corpo; omita `quick_replies`. Qualquer outro template o rejeita |

O cabeçalho `Idempotency-Key` é obrigatório (até 128 caracteres). Repetir a mesma chave com o mesmo corpo dentro de 24 horas retorna o `201` original e não envia nada; a mesma chave com um corpo diferente retorna `422 idempotency_key_reuse`. Uma requisição que falha antes de a Meta aceitá-la libera a chave, então repetir com a mesma chave envia a mensagem. Se a chamada à Meta expirar depois de sair, a chave permanece reservada por cinco minutos (novas tentativas recebem `503`) e depois é liberada; nesse caso raro, uma tentativa posterior pode entregar uma duplicata, pois a Meta não tem idempotência própria.

Os templates são lidos da Conta Comercial do WhatsApp do bot e armazenados em cache por cinco minutos. Crie-os em [Settings, Templates](/pt-br/settings/templates/).

Os erros neste endpoint usam `{"code":"...","message":"..."}`:

| Status | `code` | Quando |
| --- | --- | --- |
| `422` | `invalid_recipient` | `to` não está em E.164, ou o WhatsApp informa que o número não pode receber mensagens |
| `422` | `template_not_found` | O template não existe naquele idioma ou não está aprovado |
| `422` | `invalid_params` | `Idempotency-Key` ausente, contagem errada de parâmetros, incompatibilidade de botão ou payload, JSON malformado |
| `422` | `idempotency_key_reuse` | A chave já foi usada com uma requisição diferente |
| `429` | `rate_limited` / `rate_limit_exceeded` | Limitação do WhatsApp / cota diária da chave |
| `503` | `unavailable` | Temporário: WhatsApp indisponível, uma requisição idêntica ainda em andamento, ou resultado desconhecido |

`422` é permanente: corrija a requisição. `429`, `5xx` e timeouts podem ser repetidos com a mesma `Idempotency-Key`.

## Web chat relay

Os endpoints `/web-chats` permitem que o widget de chat do seu site coloque um visitante em contato com uma pessoa. Cada mensagem do visitante é encaminhada para o [número do WhatsApp vinculado](/pt-br/owner-assistant/link-number/) do dono do bot, e o dono responde deslizando (swipe-reply) a mensagem; veja [answer website visitors](/pt-br/owner-assistant/capabilities/). Toda sessão também aparece na caixa de entrada do dashboard com um selo **Web**, onde o dono também pode responder, portanto um número vinculado é opcional. Chame esses endpoints a partir do seu servidor, nunca do navegador: a chave de API não deve chegar a uma página web.

```http
POST /web-chats                  {"visitor_name": "Ana", "context": "Visitor: …\nAI: …"}
  → 201 {"id": "<session id>", "code": "K7QD"}
POST /web-chats/{id}/messages    {"text": "Can you automate invoices?"}
  → 201 {"seq": 42, "delivery": "sent"}
GET  /web-chats/{id}/messages?after=41
  → 200 {"data": [{"seq": 43, "direction": "agent", "text": "Yes!", "created_at": "…"}]}
```

`visitor_name` e `context` (por exemplo, a conversa que o visitante já teve com o seu próprio widget) são opcionais. As mensagens do visitante são limitadas a 1.000 caracteres. Consulte (poll) `GET …/messages` com o maior `seq` já visto para coletar as respostas do dono.

`delivery` é `sent` quando o dono recebeu no WhatsApp, `queued` quando a janela de 24 horas do dono está fechada (a mensagem fica retida e é entregue quando o dono escrever ao bot novamente), ou `received` quando nenhum número do dono está vinculado (apenas dashboard). Mensagens retidas com mais de 24 horas são descartadas.

Erros: `404` sessão inexistente, `410 session_expired` (visitante silencioso por mais de 24 horas), `429 rate_limited` (40 mensagens por sessão, 120 por bot por hora).

## Erros

| Status | Significado |
| --- | --- |
| `400` | Campos ou status de pedido inválidos; `validation_error` ou `bad_request` |
| `401` | Chave de API ausente, inválida ou revogada |
| `403` | Capacidade necessária indisponível |
| `404` | Recurso não encontrado para este bot |
| `410` | Sessão de chat web expirada |
| `422` | Janela de serviço do WhatsApp fechada, ou erro de envio de template |
| `429` | Cota diária por chave excedida (padrão de 10.000 requisições), ou um limite de taxa de chat web ou WhatsApp |

Erros de aplicação tratados têm `error` e `message`; a validação pode incluir `details`. Envios de template usam `code` e `message` em vez disso. Não presuma que todo erro tenha o mesmo envelope: o GET de cliente pode retornar um `404` vazio, e a limitação de taxa retorna apenas `{"error":"rate_limit_exceeded"}`. Falhas de provedor ou de rede também podem ocorrer; uma requisição bem-sucedida não é um recibo de leitura.

Gerencie credenciais com [API keys](/pt-br/developers/api-keys/) e receba eventos assinados com [webhooks](/pt-br/developers/webhooks/).