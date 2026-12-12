---
title: Vincule seu número de proprietário
description: Ative o acesso de administrador por bot do WhatsApp com um código e confirmação por e-mail.
translation: generated
source_hash: 9e8e366aaa89a2c940dcaaa734cf258ce88660383851faeac9989a016859c8fa
---

Vincule seu número pessoal do WhatsApp para gerenciar um bot pelo chat. A vinculação é separada para cada bot e não concede acesso a outros bots da sua conta.

## Preparar e vincular

1. Em **Settings** deste bot, em **General**, defina o e-mail de notificação para uma caixa de entrada que você controla.
2. Em **Integrations**, conecte o Gmail ou uma conta de e-mail SMTP para este mesmo bot. O ExpressAi usa essa conexão para enviar a confirmação.
3. Localize **WhatsApp admin access** e selecione **Generate link code**.
4. A partir do seu número pessoal do WhatsApp, envie o código para o número de WhatsApp deste bot dentro de 10 minutos.
5. Abra o e-mail de confirmação e conclua a confirmação por meio do link contido nele dentro de 15 minutos. Apenas enviar o código não ativa o acesso.

Volte ao cartão e verifique **Linked number**. Em seguida, envie uma mensagem ao bot a partir desse número e peça uma visão geral. Não use a linha de proprietário vinculada para testar a experiência do cliente; use uma conta diferente.

Se o e-mail não chegar, verifique o spam, o endereço de notificação e a conexão de e-mail do bot. Links expirados exigem uma nova tentativa de vinculação. Nunca compartilhe um código ou link de confirmação com alguém que você não pretende autorizar.

## Desvincular com segurança

Escolha **Unlink number** para remover o acesso de administrador desse número a este bot. As ações pendentes do proprietário e os lembretes são apagados, e o contexto da IA de administração é reiniciado. As mensagens existentes são mantidas; a antiga thread do proprietário pode aparecer no painel identificada como desvinculada. Ela não se torna uma destinatária de anúncios apenas por ter tido o acesso removido.

Leia [capacidades do assistente](/pt-br/owner-assistant/capabilities/) e [regras de confirmação](/pt-br/owner-assistant/confirmations-and-commands/) antes de solicitar ações.