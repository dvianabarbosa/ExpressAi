---
title: Glosario
description: Common ExpressAi terms for conversations, payments, channels and integrations.
translation: generated
source_hash: fd3f6d9a2b19b1ab5f79d188ad93ada8441914b2d8b4bde0525b3aa82005a673
---

## Asistentes y conversaciones

- **Bot / asistente**: un asistente de negocio con su propia configuración, canales, conocimiento e integraciones.
- **Asistente del propietario**: el chat de administración disponible en el número personal de WhatsApp vinculado a un bot. No es el asistente de clientes.
- **Conversación / hilo**: mensajes intercambiados con un contacto en un canal (WhatsApp, Instagram o chat del sitio web). Los hilos en canales distintos no comparten la memoria del cliente.
- **Memoria del propietario**: datos que el asistente del propietario guardó sobre ti, en tu hilo de propietario. El restablecimiento y la desvinculación los borran.
- **Memoria del cliente**: datos guardados sobre el cliente de ese hilo. Restablecer la memoria los borra; marcar un pedido como entregado los conserva.
- **En pausa**: los mensajes entrantes pueden registrarse mientras las respuestas automáticas están detenidas.
- **Contacto silenciado**: una entrada del directorio que silencia la automatización de WhatsApp para ese número, incluso antes del primer mensaje. No es un bloqueo de llamadas de voz.
- **Traspaso (handoff)**: pedir a una persona que se haga cargo o haga seguimiento, no una transferencia telefónica en vivo.

## Canales y comercio

- **Ventana de servicio**: las 24 horas de WhatsApp posteriores a un mensaje entrante de un cliente durante las cuales se permiten respuestas de formato libre.
- **Plantilla**: un formato de mensaje de WhatsApp aprobado por Meta; en Instagram Lab, un diseño visual. Son funciones diferentes.
- **Chat web**: un visitante del sitio web que se te transmite a través de la API; respondido por una persona, nunca por el asistente.
- **Botón de llamada**: el botón de WhatsApp para llamar a tu número de negocio; se añade al activar las llamadas de voz y se elimina al desactivarlas.
- **Coexistencia**: usar un número elegible de la app de WhatsApp Business junto con la conexión de la API.
- **Catálogo / ID de minorista**: la colección de productos de Meta y el identificador estable de un producto.
- **Checkout**: la página de pago de Stripe para un pedido. Un checkout creado no es un pago confirmado ni un pedido entregado.
- **Stripe Connect**: la conexión para cobrar pagos de clientes, independiente de tu suscripción a ExpressAi.

## Integraciones

- **Capacidad**: una función habilitada para un bot; no todas las capacidades se derivan automáticamente de su plan de suscripción.
- **Presupuesto de IA**: la asignación mensual del plan gratuito para el trabajo de IA (2 USD); cuando se agota, la IA se pausa hasta el día 1.
- **Clave de API**: un secreto que autoriza solicitudes públicas de la API para un bot.
- **Webhook**: un evento firmado que ExpressAi envía a tu receptor HTTPS.
- **Zona horaria**: el reloj del negocio usado para interpretar los horarios; algunas funciones tienen su propia anulación.

Continúa con las [capacidades del asistente del propietario](/es/owner-assistant/capabilities/) o la [referencia de la API REST](/es/developers/rest-api/).