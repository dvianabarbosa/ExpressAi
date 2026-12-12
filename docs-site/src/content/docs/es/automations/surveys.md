---
title: Crear una encuesta de clientes
description: Publica una encuesta de WhatsApp que los clientes abren directamente desde tu chat.
translation: generated
source_hash: 243c7b1ceaee35120a35193fb242ad00784c6d40d782c5d3200f3b1913776491
---

**La encuesta de clientes** envía un formulario de WhatsApp dentro del chat cuando un cliente introduce el comando que elijas. Tú creas las preguntas en ExpressAi en lugar de construir el formulario por separado en Meta.

## Antes de empezar

Conecta WhatsApp y asegúrate de que las encuestas estén disponibles para el asistente. Para recibir las respuestas por correo electrónico, configura una integración de envío de correo y tu correo de notificación en **Configuración**, **General**.

## Pasos

1. Abre **Configuración**, **Automatizaciones**, luego **Customer survey** y elige **+ New survey**.
2. Introduce un nombre y un **Trigger command** único, como `/encuesta`.
3. Escribe el texto del botón, un encabezado opcional y el mensaje que invita al cliente a abrir el formulario.
4. Añade preguntas, elige su tipo y marca las preguntas obligatorias. Coloca cada opción en su propia línea.
5. Activa la encuesta y elige **Save & publish**. Confirma que está publicada.
6. Envía el comando exacto desde un chat de cliente de prueba, completa el formulario y revisa la conversación para ver las respuestas.

## Resultado y límites

Usa hasta ocho preguntas. Las preguntas de opción necesitan entre 2 y 20 opciones, cada una de hasta 30 caracteres. Una encuesta vacía se puede guardar, pero no se publica.

Los clientes reciben un mensaje de agradecimiento tras enviarla. Editar las preguntas vuelve a publicar el formulario; desactivarla la conserva para más adelante, mientras que eliminarla la retira definitivamente. Si el menú de comandos parece desactualizado, escribe el comando completo directamente. Las encuestas son exclusivas de WhatsApp.

## Próximos pasos

Revisa las respuestas en la [bandeja de entrada](/es/conversations/inbox/) o explora otras [automatizaciones](/es/automations/).