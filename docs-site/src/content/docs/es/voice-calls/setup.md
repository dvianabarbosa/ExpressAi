---
title: Configurar las llamadas de voz
description: Activa el botón de llamada de WhatsApp y responde a las llamadas entrantes con tu asistente de voz con IA.
translation: manual
source_hash: f3e747af3ac23b0079446177f3adacf4c8301ad760861a849c9e5ba0044a9650
---

Las llamadas de voz permiten a los clientes llamar a tu número de WhatsApp Business conectado y hablar con un asistente de IA. Todos los bots tienen el panel **Llamadas de voz**; el interruptor de ese panel es el único paso necesario. No necesitas contactar con el soporte ni configurar nada en Meta.

## Activar y probar

1. Abre **Configuración** de tu bot, luego **Automatizaciones** y luego **Llamadas de voz**.
2. Activa **Responder llamadas con el asistente de IA**.
3. Define el **Nombre de saludo**, el nombre que el asistente usa al responder.
4. Selecciona **Guardar configuración de voz**.
5. Observa **Botón de llamada y buzón de voz**. ExpressAi primero configura el buzón de voz en tu número y después activa el botón de llamada de WhatsApp. El estado muestra **Configurando…** hasta que ambos se completan, y **Activo desde** una vez hecho.
6. Llama desde otra cuenta de WhatsApp. Comprueba la introducción, la información del negocio y el registro de llamada de la conversación.

El asistente informa a quien llama de que está hablando con una IA. Utiliza la personalidad del bot, el perfil del negocio y los conocimientos configurados, así que corrige esos ajustes antes de probar precios, horarios de apertura o información de entrega. El asistente finaliza la llamada por sí mismo cuando quien llama ha terminado, y cuelga tras un largo silencio por ambas partes. Los recordatorios al cliente admitidos dependen de que la automatización de recordatorios esté activada.

## Desactivar las llamadas

Desactiva **Responder llamadas con el asistente de IA** y guarda los cambios. El estado muestra **Desactivando el botón de llamada…** mientras ExpressAi elimina el botón de llamada de tu número; los clientes ya no podrán iniciar una llamada una vez que haya desaparecido. Volver a activar el interruptor repite la configuración descrita anteriormente.

## Conocer los límites

Las llamadas de voz requieren un plan de pago y que la instancia tenga una clave de OpenAI configurada: la llamada se ejecuta con la clave de la instancia y cuenta para tu presupuesto mensual de IA. Sin ambas cosas, el interruptor no se puede activar y indica qué falta, y quien llama oye que no puedes atender. Consulta [planes y uso](/es/billing/plans-and-usage/).

Las llamadas son solo entrantes: el asistente no llama a clientes ni a posibles clientes. La transferencia en vivo a una persona no está implementada. Aunque el panel incluye **Transferir a una persona**, un número de móvil y campos de disponibilidad, no confíes en ellos para conectar una llamada en vivo. El traspaso a una persona es una solicitud de seguimiento, no una transferencia telefónica.

Los contactos silenciados no son actualmente una lista de bloqueo de llamadas de voz.

A continuación, comprueba [el estado del botón de llamada y del buzón de voz](/es/voice-calls/voicemail/) y prepara los [pedidos por voz](/es/voice-calls/ordering/) si vendes productos.