---
title: Referencia de la API REST
description: Endpoints públicos, autenticación, paginación, campos de recursos, mensajes, envíos de plantillas y el relay de chat web.
translation: generated
source_hash: 5b7fee9b1572c1803e3682fb4929cf2cfcc5b48fb8692236d02300ffc5cdfe6d
---

La API pública utiliza `/api/v1` en el host de la API de ExpressAi. Define `API_BASE` con esa URL base HTTPS completa y `EXPRESSAI_API_KEY` con una clave por bot en el entorno de tu servidor. No uses el host de la documentación. Todas las rutas siguientes son relativas a esa base; no hay un segmento de ID de bot.

## Autenticación y paginación

Envía `Authorization: Bearer xai_...` o `X-Api-Key: xai_...`. Un token Bearer no vacío tiene prioridad. Todos los bots tienen acceso a la API.

```bash
curl --fail-with-body "$API_BASE/customers?offset=0&limit=50" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY"
```

Los cuatro endpoints de listado aceptan `offset` y `limit` como enteros. Un `offset` ausente o negativo se convierte en `0`. Un `limit` ausente o menor que uno se convierte en `50`; los valores por encima de `200` se convierten en `200`. Los listados correctos devuelven `200`:

```json
{"data": [], "has_more": false, "offset": 0, "limit": 50}
```

Avanza usando el `offset + limit` devuelto hasta que `has_more` sea false. Un offset más allá del número de resultados se devuelve como el número de resultados. No hay parámetros de cursor, rango de fechas ni orden. Los listados pueden cambiar mientras se pagina; no trates las páginas como una instantánea transaccional. Los IDs son cadenas opacas. Las marcas de tiempo son cadenas ISO 8601; los campos anulables pueden ser `null` en JSON.

## Clientes

`GET /customers` lista las conversaciones visibles. `GET /customers/{id}` devuelve un único objeto de cliente, no un sobre de paginación, o `404` con cuerpo vacío cuando no existe o pertenece a otro bot. Un cliente representa una conversación, no una persona entre canales.

| Campo | Tipo y significado |
| --- | --- |
| `id` | Cadena; ID de conversación/cliente |
| `channel` | Cadena; `whatsapp`, `instagram` o `web` |
| `phone` | Cadena o null; teléfono para mostrar |
| `display_name` | Cadena o null; nombre de usuario externo, en caso contrario el teléfono para mostrar; no es el nombre de perfil de WhatsApp |
| `completed_order_count` | Entero; número de pedidos completados registrados |
| `first_order_at` | Marca de tiempo o null |
| `marketing_opt_out` | Booleano |
| `memory` | Objeto con claves y valores de texto; `{}` cuando está vacío |
| `created_at` | Marca de tiempo |

```json
{"id":"customer_example","channel":"whatsapp","phone":null,"display_name":null,"completed_order_count":0,"first_order_at":null,"marketing_opt_out":false,"memory":{},"created_at":"2026-09-09T10:00:00Z"}
```

## Pedidos

`GET /orders` lista los registros de pago/compra. El parámetro opcional `status` acepta `pending`, `completed`, `failed`, `expired` o `refunded`, sin distinguir mayúsculas/minúsculas y ignorando los espacios en blanco circundantes. Vacío significa sin filtro; los valores desconocidos devuelven `400`.

| Campo | Tipo y significado |
| --- | --- |
| `id` | Cadena; ID de pago |
| `status` | Uno de los estados en minúsculas anteriores |
| `customer_id` | Cadena; ID de conversación |
| `amount_minor` | Entero o null; unidades mínimas de moneda |
| `currency` | Cadena o null |
| `checkout_url` | Cadena o null; URL de pago de Stripe |
| `created_at` | Marca de tiempo |
| `completed_at` | Marca de tiempo o null |

`completed` es el estado del pago, no una prueba de entrega física. Este endpoint no tiene contrato de creación de pedidos, reembolso ni líneas de artículo.

## Citas

`GET /appointments` lista los registros de citas, no una búsqueda en vivo de eventos de Google Calendar.

| Campo | Tipo y significado |
| --- | --- |
| `id` | Cadena; ID de la cita |
| `customer_id` | Cadena; ID de conversación |
| `status` | `scheduled`, `reminded` o `cancelled` |
| `appointment_at` | Marca de tiempo |
| `summary` | Cadena |
| `created_at` | Marca de tiempo |

`reminded` registra el procesamiento del recordatorio, no la asistencia. No hay filtro de estado ni endpoint de escritura de citas en esta API.

## Productos

`GET /products` lee el catálogo de Meta del bot a través de una caché de cinco minutos. Las escrituras del panel y los cambios de stock invalidan la caché. El ID del producto es el ID de minorista estable de Meta, no un ID de producto de Stripe.

| Campo | Tipo y significado |
| --- | --- |
| `id` | Cadena; ID de minorista |
| `name` | Cadena |
| `description` | Cadena o null |
| `amount_minor` | Entero; precio en unidades mínimas de moneda |
| `currency` | Cadena |
| `stock_quantity` | Entero o null; inventario de Meta |
| `available` | Booleano |
| `image_url` | Cadena o null |
| `category` | Cadena o null |

No hay rutas públicas de escritura de productos ni rutas GET individuales para producto, pedido o cita.

## Enviar un mensaje

`POST /messages` acepta JSON con `customer_id` y `text` obligatorios y no vacíos. El texto está limitado a 4096 caracteres. El cliente debe pertenecer al bot de la clave. Un número de teléfono o un usuario de Instagram no pueden sustituir al ID de cliente.

```bash
curl --fail-with-body "$API_BASE/messages" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY" \
  -H "Content-Type: application/json" \
  --data '{"customer_id":"customer_example","text":"Your order is ready."}'
```

Las solicitudes correctas devuelven `201`:

```json
{"id":"message_example","customer_id":"customer_example","text":"Your order is ready.","created_at":"2026-09-09T10:00:00Z"}
```

Los mensajes siguen el canal de WhatsApp o Instagram de la conversación. Los envíos por API no pausan el bot para la intervención humana. Este endpoint no es una comprobación de consentimiento ni un medio de contacto en frío: respeta tú mismo las exclusiones voluntarias y las normas de la plataforma.

Los envíos de formato libre de WhatsApp requieren un mensaje entrante del cliente en las últimas 24 horas; de lo contrario, la API devuelve `422` con `error: outside_messaging_window`. Fuera de la ventana, usa **Enviar una plantilla** más abajo. Instagram sigue sujeto a las restricciones de mensajería de Meta; esta API no ofrece la misma garantía de error de ventana local para Instagram. No puede iniciar una conversación con un usuario buscado. Las conversaciones de chat web se rechazan: a un visitante del sitio web le responde una persona, a través del relay de chat web (más abajo) o del panel. Este endpoint no tiene clave de idempotencia; comprueba la conversación tras un tiempo de espera ambiguo antes de reintentar un POST.

## Enviar una plantilla

`POST /template-messages` envía una plantilla de WhatsApp **aprobada** desde el número del bot a cualquier número de teléfono. El destinatario no necesita ser un cliente existente, y no se registra nada como conversación. Sigues siendo responsable de contar con el consentimiento del destinatario.

```bash
curl --fail-with-body "$API_BASE/template-messages" \
  -H "Authorization: Bearer $EXPRESSAI_API_KEY" \
  -H "Idempotency-Key: 6f1c2b9e-0d4a-4c1e-9f57-2a8e3d1b7c40" \
  -H "Content-Type: application/json" \
  --data '{"to":"+34611222333","template":"visit_request","language":"es","body_params":["María","Tue 20/10 10:00","K7QD2M"],"quick_replies":[{"title":"Accept","payload":"accept:K7QD2M"},{"title":"Decline","payload":"decline:K7QD2M"}]}'
```

El éxito devuelve `201` con `{"id":"<WhatsApp message id>","status":"sent"}`, solo después de que Meta haya aceptado el mensaje.

| Campo | Reglas |
| --- | --- |
| `to` | Obligatorio; número de teléfono en formato E.164, como `+34611222333` |
| `template`, `language` | Obligatorio; una plantilla `APPROVED` en la cuenta de WhatsApp Business de este bot en ese idioma |
| `body_params` | Debe coincidir exactamente con el número de variables del cuerpo de la plantilla; texto de una línea, sin saltos de línea ni tabulaciones |
| `quick_replies` | Opcional. Si está presente, enumera **todos** los botones de respuesta rápida de la plantilla, en orden, con `title` igual a la etiqueta aprobada. Cada `payload` (hasta 256 caracteres) vuelve sin cambios en el webhook [`message.received`](/es/developers/webhooks/) |
| `button_params` | Solo para plantillas de código de un solo uso (**Authentication**): envía el código tanto en `body_params` como en `button_params`, por ejemplo `["483920"]` en cada uno. Exactamente un valor de hasta 15 caracteres, igual al código del cuerpo; omite `quick_replies`. Cualquier otra plantilla lo rechaza |

La cabecera `Idempotency-Key` es obligatoria (hasta 128 caracteres). Repetir la misma clave con el mismo cuerpo en 24 horas devuelve el `201` original y no envía nada; la misma clave con un cuerpo distinto devuelve `422 idempotency_key_reuse`. Una solicitud que falla antes de que Meta la acepte libera la clave, por lo que un reintento con la misma clave sí envía. Si la llamada a Meta agota el tiempo de espera tras salir, la clave permanece reservada durante cinco minutos (los reintentos reciben `503`) y después se libera; en ese caso excepcional, un reintento posterior podría entregar un duplicado, porque Meta no tiene idempotencia propia.

Las plantillas se leen de la cuenta de WhatsApp Business del bot y se almacenan en caché durante cinco minutos. Créalas en [Configuración, Plantillas](/es/settings/templates/).

Los errores de este endpoint usan `{"code":"...","message":"..."}`:

| Estado | `code` | Cuándo |
| --- | --- | --- |
| `422` | `invalid_recipient` | `to` no está en formato E.164, o WhatsApp indica que el número no puede recibir mensajes |
| `422` | `template_not_found` | La plantilla no existe en ese idioma o no está aprobada |
| `422` | `invalid_params` | Falta `Idempotency-Key`, número de parámetros incorrecto, discrepancia de botón o payload, JSON mal formado |
| `422` | `idempotency_key_reuse` | La clave ya se usó con una solicitud diferente |
| `429` | `rate_limited` / `rate_limit_exceeded` | Limitación de WhatsApp / cuota diaria de la clave |
| `503` | `unavailable` | Temporal: WhatsApp no disponible, una solicitud idéntica aún en curso, o un resultado desconocido |

`422` es permanente: corrige la solicitud. `429`, `5xx` y los tiempos de espera agotados se pueden reintentar con la misma `Idempotency-Key`.

## Relay de chat web

Los endpoints de `/web-chats` permiten que el widget de chat de tu sitio web ponga en contacto a un visitante con una persona. Cada mensaje del visitante se reenvía al [número de WhatsApp vinculado](/es/owner-assistant/link-number/) del propietario del bot, y el propietario responde deslizando para responder (swipe-reply) a ese mensaje; consulta [responder a visitantes del sitio web](/es/owner-assistant/capabilities/). Cada sesión también aparece en la bandeja de entrada del panel con una insignia **Web**, donde el propietario también puede responder, por lo que un número vinculado es opcional. Llama a estos endpoints desde tu servidor, nunca desde el navegador: la clave de la API no debe llegar a una página web.

```http
POST /web-chats                  {"visitor_name": "Ana", "context": "Visitor: …\nAI: …"}
  → 201 {"id": "<session id>", "code": "K7QD"}
POST /web-chats/{id}/messages    {"text": "Can you automate invoices?"}
  → 201 {"seq": 42, "delivery": "sent"}
GET  /web-chats/{id}/messages?after=41
  → 200 {"data": [{"seq": 43, "direction": "agent", "text": "Yes!", "created_at": "…"}]}
```

`visitor_name` y `context` (por ejemplo, la conversación que el visitante ya tuvo con tu propio widget) son opcionales. Los mensajes del visitante están limitados a 1000 caracteres. Sondea `GET …/messages` con el `seq` más alto que hayas visto para recoger las respuestas del propietario.

`delivery` es `sent` cuando el propietario lo recibió en WhatsApp, `queued` cuando la ventana de 24 horas del propietario está cerrada (se retiene y se entrega cuando el propietario vuelve a escribir al bot), o `received` cuando no hay ningún número de propietario vinculado (solo panel). Los mensajes retenidos con más de 24 horas de antigüedad se descartan.

Errores: `404` no existe tal sesión, `410 session_expired` (visitante en silencio durante más de 24 horas), `429 rate_limited` (40 mensajes por sesión, 120 por bot por hora).

## Errores

| Estado | Significado |
| --- | --- |
| `400` | Campos o estado de pedido inválidos; `validation_error` o `bad_request` |
| `401` | Clave de API ausente, inválida o revocada |
| `403` | Capacidad requerida no disponible |
| `404` | Recurso no encontrado para este bot |
| `410` | Sesión de chat web expirada |
| `422` | Ventana de servicio de WhatsApp cerrada, o un error de envío de plantilla |
| `429` | Cuota diaria por clave superada (por defecto 10 000 solicitudes), o un límite de frecuencia de chat web o WhatsApp |

Los errores de aplicación gestionados tienen `error` y `message`; la validación puede incluir `details`. Los envíos de plantillas usan `code` y `message` en su lugar. No supongas que todos los errores tienen el mismo formato: el GET de cliente puede devolver un `404` vacío, y la limitación de frecuencia devuelve solo `{"error":"rate_limit_exceeded"}`. También pueden producirse fallos del proveedor o de red; una solicitud correcta no es un acuse de lectura.

Gestiona las credenciales con [Claves de API](/es/developers/api-keys/) y recibe eventos firmados con [webhooks](/es/developers/webhooks/).