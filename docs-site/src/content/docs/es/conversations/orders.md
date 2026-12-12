---
title: Registrar pedidos entregados
description: Registra las compras completadas desde la conversación sin confundir la entrega con el pago.
translation: generated
source_hash: 9eda2d12f21b98d6511f3d046af5a4687b30cf45aa2a777e6060cd7683e64cdd
---

Utiliza **Marcar como entregado** después de haber completado realmente un pedido. Registra una compra completada para el cliente y ayuda al asistente a reconocer a los clientes recurrentes.

## Antes de empezar

Confirma el cliente y el pedido correctos en **Conversaciones**. Para el pago mediante catálogo, los productos deben estar disponibles en tu catálogo de Meta conectado y Stripe debe estar conectado. El botón de entrega no es un botón de confirmación de pago o compra.

## Pasos

1. Abre la conversación del cliente y revisa los artículos acordados, los detalles de entrega y la información de pago.
2. Completa la entrega o el servicio fuera del panel como de costumbre.
3. Selecciona **Marcar como entregado** una vez para ese pedido completado.
4. Comprueba el número de compras del cliente. Después de la primera entrega registrada, dejará de mostrarse como **cliente primerizo**.

## Resultado y límites

Cada clic añade una compra; no vuelvas a hacer clic para actualizar el estado. Esta acción no cobra al cliente, no modifica el stock de Meta ni emite por sí misma una recompensa por recomendación. El pago mediante catálogo es lo que reduce el stock registrado; la finalización de la recomendación sigue su propio flujo de pedido.

El asistente inicia el siguiente intercambio sin repetir la conversación del pedido anterior. Los datos guardados del cliente, como una dirección, siguen disponibles, y el historial de mensajes permanece visible. Marcar como entregado no reanuda automáticamente un asistente en pausa.

## Próximos pasos

Revisa la [memoria del cliente](/es/conversations/customer-memory/) o configura las [recompensas por recomendación](/es/automations/referral-rewards/).