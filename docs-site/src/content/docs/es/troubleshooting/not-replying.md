---
title: El asistente no responde
description: Diagnostica respuestas silenciosas sin eliminar conversaciones ni reconectar innecesariamente.
translation: manual
source_hash: 6f20309de329aa447b889830cde53ec3f393d852dd312e0e290709881fe90d8a
---

Envía un mensaje de texto corto desde una cuenta de cliente independiente y comprueba si aparece en **Conversaciones**. Las ráfagas de texto de WhatsApp se combinan tras un breve periodo de inactividad, por lo que varios mensajes rápidos pueden recibir una única respuesta combinada. Espera la respuesta en lugar de enviar pruebas repetidas de inmediato.

## Si el mensaje aparece

| Comprobación | Qué hacer |
| --- | --- |
| Conversación en pausa | Una respuesta manual o una toma de control pueden haber pausado la automatización. Selecciona **Resume bot** cuando quieras devolver el control. |
| Contacto silenciado | Revisa **Configuración**, **General**, **Contactos**. Quita el silencio de forma intencionada, o usa **Unmute and resume** en la conversación. Resume-all omite los contactos silenciados. |
| Modo de respuesta | Si está seleccionado **Whitelist**, añade el número de prueba con su código de país o elige el modo de respuesta más amplio adecuado. |
| Límite diario o mensual | Comprueba el límite diario del bot y el uso de **Billing** de la cuenta. Son contadores independientes. |
| Presupuesto de IA agotado, o tu clave de IA ha dejado de funcionar | Un aviso en el panel y la barra **AI budget this month** en **Billing** lo muestran. Cada cliente recibe un aviso breve y, después, silencio hasta el día 1. Responde manualmente o añade o sustituye tu clave de Anthropic en **Your AI keys**; consulta [Presupuesto de IA](/es/billing/plans-and-usage/). |
| Vacaciones u horario de atención | Verifica fechas, horas y zona horaria. Un cierre cambia lo que el asistente puede ofrecer y puede bloquear los pedidos; no siempre se trata de un fallo silencioso. |
| Número del propietario vinculado | Este número llega al asistente del propietario, no al flujo del cliente. Prueba desde otra cuenta. |

No restablezcas la memoria como solución de conexión: borra el contexto y los datos guardados sin reparar la entrega. Reanudar tampoco significa que todos los mensajes recibidos durante la pausa se respondan retroactivamente; envía una nueva prueba.

## Si falta el mensaje

Primero comprueba el número conectado o la cuenta de Instagram. Confirma que el cliente envió el mensaje a la cuenta prevista y, después, sigue [la solución de problemas de conexión de WhatsApp](/es/troubleshooting/whatsapp-connection/) o [la solución de problemas de Instagram](/es/troubleshooting/instagram/).

Si sigue fallando, proporciona al equipo de soporte el nombre del bot, el canal, la hora de la prueba y la zona horaria, el estado visible y el texto del error. Excluye contraseñas, tokens y el contenido de mensajes privados de clientes a menos que sea explícitamente necesario a través de un canal de soporte adecuado.