---
title: Vincule seu número de proprietário
description: Ative o acesso de administrador por bot do WhatsApp com um código e confirmação por e-mail.
translation: generated
source_hash: d08e2f201ccca0c3c3ede100345b23955ab48ed48f6ef81cf5060adaeac66532
---

Vincule seu número pessoal do WhatsApp para gerenciar um bot pelo chat. A vinculação é separada para cada bot e não concede acesso a outros bots da sua conta.

## Preparar e vincular

O bot precisa de um número de WhatsApp conectado, e seu telefone deve usar um número diferente.

1. Em **Settings** deste bot, abra **Integrations** e localize **WhatsApp admin access**.
2. Selecione **Link my phone**.
3. A partir do seu número pessoal do WhatsApp, envie o código para o número de WhatsApp deste bot dentro de 10 minutos. No telefone, **Send in WhatsApp** abre a conversa com o código já escrito.
4. Abra o e-mail de confirmação, enviado ao endereço com o qual você faz login, e confirme pelo link dentro de 15 minutos. Apenas enviar o código não ativa o acesso.

O bot não precisa de uma conta de e-mail para isso. Quando um telefone é vinculado ou desvinculado, o ExpressAi avisa por e-mail o endereço com o qual você faz login e também o e-mail de notificação do bot, se for diferente.

Volte ao cartão e verifique **Linked number**. Em seguida, envie uma mensagem ao bot a partir desse número e peça uma visão geral. Não use a linha de proprietário vinculada para testar a experiência do cliente; use uma conta diferente.

Se o e-mail não chegar, verifique o spam e a caixa de entrada do endereço com o qual você faz login. Em uma instância auto-hospedada, o operador deve configurar antes o e-mail da plataforma. Links expirados exigem uma nova tentativa de vinculação. Nunca compartilhe um código ou link de confirmação com alguém que você não pretende autorizar.

## Desvincular com segurança

Escolha **Unlink number** para remover o acesso de administrador desse número a este bot. As ações que aguardam aprovação são recusadas, os lembretes são apagados e o contexto da IA de administração é reiniciado. As mensagens existentes são mantidas; a antiga thread do proprietário pode aparecer no painel identificada como desvinculada. Ela não se torna uma destinatária de anúncios apenas por ter tido o acesso removido.

Vincular outro telefone faz o mesmo com o anterior.

Leia [capacidades do assistente](/pt-br/owner-assistant/capabilities/) e [regras de confirmação](/pt-br/owner-assistant/confirmations-and-commands/) antes de solicitar ações.