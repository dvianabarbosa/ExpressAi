---
title: Webhooks
description: Receba eventos assinados de clientes e pedidos e verifique entregas com segurança.
translation: generated
source_hash: ef65d13bbbeaae76f55a11e3f8a8ed204b2c9c9dd4b265a2c125ac2d916c6d6b
---

Em **Settings**, **Integrations**, **Webhooks**, selecione **Add endpoint**, insira uma URL HTTPS pública e escolha os eventos. Todo bot possui webhooks. Guarde o segredo de assinatura `whsec_...` do endpoint quando exibido; ele é separado da sua chave de API REST. Endereços de receptor privados e locais não são suportados.

## Eventos e payloads

| Event | Meaning |
| --- | --- |
| `customer.created` | Uma nova conversa de cliente é criada, incluindo importações suportadas |
| `customer.updated` | Alterações do cliente, como entrega registrada, rótulo de telefone ou atribuição de indicação |
| `order.created` | O checkout é criado |
| `order.paid` | O Stripe confirma o pagamento |
| `order.cancelled` | Um pagamento é estornado; não se refere a um checkout simplesmente expirando |
| `message.received` | Um texto de WhatsApp recebido, ou um toque no botão de resposta rápida de um template. Opt-in: nunca selecionado por padrão |

Os objetos `data` de clientes e pedidos usam os [campos de recurso REST](/pt-br/developers/rest-api/), incluindo o `memory` do cliente. Esses eventos não são um feed de auditoria completo para cada edição possível.

### `message.received`

Como carrega o que os clientes escrevem, **WhatsApp message received (text or button tap)** não vem pré-selecionado em um novo endpoint; marque-o você mesmo. Seu `data`:

```json
{"message_id":"wamid.example","from":"+34611222333","text":"Accept","button_payload":"accept:K7QD2M","context_message_id":"wamid.example2","received_at":"2026-10-20T08:01:02Z"}
```

`from` está no formato E.164. Uma mensagem digitada define `text` e deixa `button_payload` como `null`. Um toque em resposta rápida define `button_payload` com o payload exato que você forneceu ao [enviar o template](/pt-br/developers/rest-api/) e `text` com o rótulo do botão. `context_message_id` é a mensagem à qual o cliente respondeu, ou `null`. Imagens, áudios, documentos, localizações, seleções de lista, pedidos e reações não disparam esse evento. Há um evento por mensagem recebida, e o `id` do envelope permanece o mesmo entre as tentativas de repetição.

```json
{"id":"delivery_example","type":"customer.updated","created_at":"2026-09-09T10:00:00Z","bot_id":"bot_example","data":{"test":true,"message":"ExpressAi webhook test delivery"}}
```

Este é o formato sintético do **Send test**: `customer.updated` com dados de teste, não um cliente real. As entregas normais contêm o objeto do recurso. Trate os IDs como opacos.

```http
Content-Type: application/json
X-ExpressAi-Event: customer.updated
X-ExpressAi-Delivery-Id: delivery_example
X-ExpressAi-Timestamp: 1788948000
X-ExpressAi-Signature: sha256=<hex>
```

## Verifique antes de processar

A assinatura é `sha256=` seguido do HMAC-SHA256 em hexadecimal minúsculo de `timestamp + "." + raw body`, usando o segredo de assinatura completo como chave. Capture os bytes originais do corpo antes da análise JSON; reserializar o JSON altera a assinatura. O timestamp é em segundos Unix referente à tentativa de entrega, não necessariamente ao momento de criação do evento.

```js
const crypto = require("node:crypto");

function verify(secret, timestamp, rawBody, signature) {
  if (typeof timestamp !== "string" || !/^\d+$/.test(timestamp)) return false;
  const seconds = Number(timestamp);
  if (!Number.isSafeInteger(seconds)) return false;
  if (Math.abs(Date.now() / 1000 - seconds) > 300) return false;
  if (typeof signature !== "string" || !/^sha256=[0-9a-f]{64}$/.test(signature)) return false;
  if (!Buffer.isBuffer(rawBody)) return false;
  const expected = crypto.createHmac("sha256", secret)
    .update(timestamp + ".", "utf8")
    .update(rawBody)
    .digest();
  const received = Buffer.from(signature.slice(7), "hex");
  return received.length === expected.length && crypto.timingSafeEqual(received, expected);
}
```

Rejeite a verificação em caso de falha. Persista o ID de entrega junto com seu trabalho em fila e deduplique-o antes de efeitos colaterais. Responda com `2xx` dentro de 10 segundos e, depois, realize o trabalho mais lento de forma assíncrona. Mantenha o relógio do receptor sincronizado para as verificações de timestamp.

## Novas tentativas e manutenção

A entrega é feita pelo menos uma vez. As falhas são repetidas após 1 minuto, 5 minutos, 15 minutos, 1 hora, 4 horas e 12 horas, totalizando até sete tentativas. Vinte falhas consecutivas desativam automaticamente o endpoint. Endpoints desativados ou excluídos não continuam as tentativas normais; reativá-los não garante a reentrega de envios abandonados.

Use **Recent deliveries** e **Send test** para diagnosticar seu receptor. Corrija-o antes de reativar. **Rotate secret** altera a chave de assinatura para tentativas subsequentes, incluindo novas tentativas; coordene a atualização no receptor. Reconcilie dados ausentes por meio do REST, em vez de depender da ordem dos webhooks ou de retenção indefinida.

Consulte [API keys](/pt-br/developers/api-keys/) para as credenciais usadas por ações REST no Zapier, Make ou em seu próprio software.