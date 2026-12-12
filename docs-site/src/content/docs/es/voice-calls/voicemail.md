---
title: Botón de llamada y buzón de voz
description: Conozca el botón de llamada y el estado del buzón de voz, y reintente una configuración fallida.
translation: manual
source_hash: a111386d593d1beef42cc734582d293042722615069c8326b9a765f2aaa9973e
---

Cuando activa las llamadas de voz, ExpressAi configura dos cosas en su número de WhatsApp, en este orden: el buzón de voz y, después, el botón de llamada que los clientes pulsan para llamarle. Ambos aparecen bajo un único estado.

El buzón de voz es la alternativa cuando se rechaza una llamada entrante de WhatsApp o no se responde en 20 segundos. Quien llama escucha un anuncio y puede dejar un mensaje en la conversación de WhatsApp. No se trata de una transferencia en directo ni de un buzón independiente de ExpressAi.

## Comprobar el estado

Abra **Configuración**, **Automatizaciones**, **Llamadas de voz** y busque **Botón de llamada y buzón de voz**. **Lo que escuchan quienes llaman** muestra el anuncio según el nombre del bot, el idioma y el nombre de saludo.

- **Aún no configurado**: no se ha ejecutado ninguna configuración. Compruebe que hay un número conectado y guarde con la respuesta de IA activada.
- **Configurando…**: la configuración está en curso; el panel se actualiza automáticamente.
- **Activo desde**: Meta aceptó el anuncio y el botón de llamada; la fecha registra esa configuración.
- **Desactivando el botón de llamada…**: ha desactivado las llamadas de voz y se está eliminando el botón; el panel se actualiza automáticamente.
- **Fallido**: lea el motivo junto al estado. No se reintenta por sí solo.

## Reintentar o cambiarlo

Guarde cualquier cambio en el nombre de saludo antes de seleccionar **Volver a aplicar**. El botón no está disponible mientras la configuración o la desactivación están en curso, ni mientras el saludo difiera de su valor guardado. Si la configuración vuelve a fallar, comparta el texto del error con el equipo de soporte, sin incluir las credenciales de la cuenta.

Cambiar el nombre del bot, el idioma o el número conectado activa un nuevo anuncio automáticamente mientras las llamadas de voz estén activadas. Vuelva a comprobar el estado después de esos cambios y haga una prueba desde otra cuenta. Si falta tu propia clave de OpenAI o deja de funcionar, un nuevo anuncio puede fallar; corrige la clave en **Your AI keys**, en la página de Billing, y después seleccione **Volver a aplicar**.

Vuelva a [la configuración de voz](/es/voice-calls/setup/) para comprobar el flujo completo de llamadas.