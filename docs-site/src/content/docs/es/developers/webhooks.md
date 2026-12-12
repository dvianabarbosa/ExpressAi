---
title: Webhooks
description: Recibe eventos firmados de clientes y pedidos, y verifica las entregas de forma segura.
translation: generated
source_hash: dfb757c154dc33560d4135d0ffc743e618fe316a10c98580df7a2532adfdb19c
---

En **Configuración**, **Integraciones**, **Webhooks**, selecciona **Add endpoint**, introduce una URL pública HTTPS y elige los eventos. Todos los bots tienen webhooks. Guarda el secreto de firma `whsec_...` del endpoint cuando se muestre; es independiente de tu clave de API REST. No se admiten direcciones privadas ni de receptor local.

## Events and payloads

| Event | Meaning |
| --- | --- |
| `customer.created` | Se crea una nueva conversación de cliente, incluidas las importaciones compatibles |
| `customer.updated` | Cambios del cliente, como entrega registrada, etiqueta de teléfono o asignación de referido |
| `order.created` | Se crea el checkout |
| `order.paid` | Stripe confirma el pago |
| `order.cancelled` | Se reembolsa un pago; no se trata de un simple vencimiento del checkout |
| `message.received` | Un texto entrante de WhatsApp, o la pulsación de un botón de respuesta rápida de una plantilla. Opcional: nunca seleccionado por defecto |

Los objetos `data` de clientes y pedidos utilizan los [campos de recursos REST](/es/developers/rest-api/), incluida la `memory` del cliente. Estos eventos no constituyen un feed de auditoría completo para cada posible edición.

### `message.received`

Dado que transporta lo que escriben los clientes, **WhatsApp message received (text or button tap)** no está preseleccionado en un nuevo endpoint; márcalo tú mismo. Su `data`:

```json
{"message_id":"wamid.example","from":"+34611222333","text":"Accept","button_payload":"accept:K7QD2M","context_message_id":"wamid.example2","received_at":"2026-10-20T08:01:02Z"}
```

`from` está en formato E.164. Un mensaje escrito establece `text` y deja `button_payload` en `null`. Una pulsación de respuesta rápida establece `button_payload` con el payload exacto que diste al [enviar la plantilla](/es/developers/rest-api/) y `text` con la etiqueta del botón. `context_message_id` es el mensaje al que respondió el cliente, o `null`. Las imágenes, el audio, los documentos, las ubicaciones, las selecciones de listas, los pedidos y las reacciones no emiten este evento. Hay un evento por cada mensaje entrante, y el `id` del sobre se mantiene igual en los reintentos.

```json
{"id":"delivery_example","type":"customer.updated","created_at":"2026-09-09T10:00:00Z","bot_id":"bot_example","data":{"test":true,"message":"ExpressAi webhook test delivery"}}
```

Esta es la forma sintética de **Send test**: `customer.updated` con datos de prueba, no un cliente real. Las entregas normales contienen el objeto del recurso. Trata los ID como opacos.

```http
Content-Type: application/json
X-ExpressAi-Event: customer.updated
X-ExpressAi-Delivery-Id: delivery_example
X-ExpressAi-Timestamp: 1788948000
X-ExpressAi-Signature: sha256=<hex>
```

## Verify before processing

La firma es `sha256=` seguido del HMAC-SHA256 en hexadecimal minúscula de `timestamp + "." + raw body`, usando el secreto de firma completo como clave. Captura los bytes originales del cuerpo antes del análisis JSON; volver a serializar el JSON cambia la firma. La marca de tiempo son segundos Unix del intento de entrega, no necesariamente el momento de creación del evento.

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

Rechaza cualquier verificación fallida. Conserva el ID de entrega junto con tu trabajo en cola y deduplícalo antes de producir efectos secundarios. Responde con `2xx` en un plazo de 10 segundos y, después, realiza el trabajo lento de forma asíncrona. Mantén el reloj del receptor sincronizado para las comprobaciones de marca de tiempo.

## Retries and maintenance

La entrega es «al menos una vez» (at least once). Los fallos se reintentan tras 1 minuto, 5 minutos, 15 minutos, 1 hora, 4 horas y 12 horas, hasta un total de siete intentos. Veinte fallos consecutivos desactivan automáticamente el endpoint. Los endpoints desactivados o eliminados no continúan con los reintentos normales; volver a activarlos no garantiza la reproducción de las entregas abandonadas.

Usa **Recent deliveries** y **Send test** para diagnosticar tu receptor. Corrígelo antes de volver a activarlo. **Rotate secret** cambia la clave de firma para los intentos posteriores, incluidos los reintentos; coordina la actualización del receptor. Concilia los datos faltantes mediante REST en lugar de depender del orden de los webhooks o de una retención indefinida.

Consulta [API keys](/es/developers/api-keys/) para conocer las credenciales utilizadas por las acciones REST en Zapier, Make o tu propio software.