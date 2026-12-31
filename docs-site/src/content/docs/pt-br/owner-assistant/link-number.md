---
title: Vincule seu número de proprietário
description: Gerencie seus assistentes pelo seu próprio WhatsApp, com um contato para toda a conta ou uma vinculação por bot.
translation: generated
source_hash: d6f8d65b1820a92b300e00538232ab54c2d213df03415b7665845f343854a0df
---

Vincule seu número pessoal do WhatsApp para gerenciar seus assistentes pelo chat. Há duas formas, e o painel mostra a que se aplica a você:

- **Um contato para toda a conta.** O ExpressAi fornece um número de WhatsApp para o qual você escreve, e uma única vinculação cobre todos os seus assistentes. Abra **Account**: se aparecer **Manage from WhatsApp**, use esta forma.
- **Uma vinculação por bot.** Você escreve para o número do próprio bot, e cada bot é vinculado separadamente. Use esta forma se **Account** levar você aos seus bots, ou enquanto seu contato estiver sendo preparado.

## Vincular sua conta

Para isso, seus assistentes não precisam de um número de WhatsApp conectado. Use seu WhatsApp pessoal, não um número em que um dos seus assistentes responde.

1. No painel, abra **Account** e localize **Manage from WhatsApp**.
2. Selecione **Link my phone**.
3. Escaneie o código QR com seu telefone, ou selecione **Send in WhatsApp** se já estiver nele. Envie a mensagem como está, dentro de 10 minutos.
4. Abra o e-mail de confirmação, enviado ao endereço com o qual você faz login, e confirme pelo link dentro de 15 minutos. Apenas enviar a mensagem não ativa o acesso.

Você também pode começar pela página de um assistente: arraste o assistente até o telefone, ou selecione **Move to my phone**, e continue a partir da etapa 3.

O WhatsApp mostra então **✅ Phone linked**, e o cartão mostra **Linked number**. Salve o número como contato e peça uma visão geral por texto ou mensagem de voz.

Se você tiver vários assistentes, o chat pergunta a qual deles você se refere. Envie `/bots` para trocar. Um telefone só pode gerenciar uma conta. Se ele já estava vinculado a um dos seus bots, essa vinculação passa para a sua conta.

Quem estiver com esse telefone poderá ler as conversas dos seus clientes.

## Vincular um único bot

O bot precisa de um número de WhatsApp conectado, e seu telefone deve usar um número diferente.

1. Em **Settings** deste bot, abra **Integrations** e localize **WhatsApp admin access**.
2. Selecione **Link my phone**.
3. A partir do seu número pessoal do WhatsApp, envie o código para o número de WhatsApp deste bot dentro de 10 minutos. No telefone, **Send in WhatsApp** abre a conversa com o código já escrito.
4. Abra o e-mail de confirmação, enviado ao endereço com o qual você faz login, e confirme pelo link dentro de 15 minutos. Apenas enviar o código não ativa o acesso.

O bot não precisa de uma conta de e-mail para isso. Quando um telefone é vinculado ou desvinculado, o ExpressAi avisa por e-mail o endereço com o qual você faz login e também o e-mail de notificação do bot, se for diferente.

Volte ao cartão e verifique **Linked number**. Em seguida, envie uma mensagem ao bot a partir desse número e peça uma visão geral. Não use a linha de proprietário vinculada para testar a experiência do cliente; use uma conta diferente.

## Se algo falhar

- **"Something went wrong" em WhatsApp admin access.** Recarregue a página. Se sua conta acabou de receber o próprio contato, os bots não podem mais ser vinculados um a um: abra **Account** e vincule seu telefone ali.
- **O código é inválido ou expirou.** Gere outro no painel e envie-o sem alterar a mensagem.
- **O chat só responde que você deve vincular seu telefone.** Você está escrevendo de um telefone que não está vinculado, ou ainda não abriu o e-mail de confirmação.

Se o e-mail não chegar, verifique o spam e a caixa de entrada do endereço com o qual você faz login. Em uma instância auto-hospedada, o operador deve configurar antes o e-mail da plataforma. Links expirados exigem uma nova tentativa de vinculação. Nunca compartilhe um código ou link de confirmação com alguém que você não pretende autorizar.

## Desvincular com segurança

Escolha **Unlink number** para remover o acesso de administrador desse número a este bot. As ações que aguardam aprovação são recusadas, os lembretes são apagados e o contexto da IA de administração é reiniciado. As mensagens existentes são mantidas; a antiga thread do proprietário pode aparecer no painel identificada como desvinculada. Ela não se torna uma destinatária de anúncios apenas por ter tido o acesso removido.

Para o contato da conta, selecione **Unlink** em **Account** ou envie `/unlink` no chat. O mesmo acontece em todos os seus assistentes.

Vincular outro telefone faz o mesmo com o anterior.

Leia [capacidades do assistente](/pt-br/owner-assistant/capabilities/) e [regras de confirmação](/pt-br/owner-assistant/confirmations-and-commands/) antes de solicitar ações.