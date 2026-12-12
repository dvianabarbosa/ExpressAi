---
title: Realizar pedidos por voz
description: Prepara tu catálogo y conexión de pago para pedidos durante llamadas de WhatsApp.
translation: generated
source_hash: 482b25462ab47aa2f0e1b8e0390c723982030ec0edbbdeb21a30a775741f7cbf
---

El asistente de voz puede montar un pedido a partir de tu catálogo de Meta y enviar un enlace de pago de Stripe a la conversación de WhatsApp de quien llama. Un acuerdo verbal no es un pago completado.

## Before taking orders

Activa las llamadas de voz, adjunta el catálogo de Meta correcto, comprueba los precios y la disponibilidad de los productos, y conecta Stripe en **Configuración**, **Integraciones**. Mantén actualizadas las zonas de reparto, las instrucciones de recogida y los plazos límite de pedido en la configuración y el conocimiento del bot. Los pedidos no están disponibles durante un cierre por vacaciones activo.

## What the caller experiences

1. El asistente comenta los productos disponibles y las cantidades.
2. Repite cada artículo, la cantidad, el total, la opción de recogida o entrega, la dirección de entrega si es necesaria, y el día de servicio. Si el plazo límite ha pasado, explica el siguiente día de servicio.
3. Pide una confirmación verbal explícita antes de crear el pago.
4. El enlace de pago llega por WhatsApp. El asistente puede esperar brevemente la confirmación del pago; no recoge los datos de la tarjeta en voz alta.

Si la confirmación no llega durante la llamada, comprueba el estado del pago antes de considerar el pedido como pagado. No crees otro pago solo porque quien llama todavía no ha visto una confirmación. Si el enlace no pudo entregarse o el resultado es incierto, el asistente solicita el seguimiento de una persona.

## When a person must help

Las preguntas sobre alérgenos o ingredientes, los cambios en un pedido existente, las cancelaciones y los reembolsos requieren una persona. Para una dirección fuera de la zona de reparto, el asistente puede ofrecer la recogida. Si quien llama rechaza el pago por enlace, solicita el seguimiento en lugar de inventar otro método de pago. El traspaso no transfiere la llamada en curso.

Consulta [configuración del catálogo](/es/settings/catalog/) y [pedidos y entregas](/es/conversations/orders/) para conocer las comprobaciones por parte del propietario.