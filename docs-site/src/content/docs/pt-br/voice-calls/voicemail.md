---
title: Botão de chamada e correio de voz
description: Entenda o status do botão de chamada e do correio de voz, e refaça uma configuração que falhou.
translation: manual
source_hash: 6bbd4b8f7c09cf8d91c40d5cd2728aac0835edff5d44d038a0012d73b0b8f3a1
---

Quando você ativa as chamadas de voz, o ExpressAi configura duas coisas no seu número do WhatsApp, nesta ordem: correio de voz e, depois, o botão de chamada que os clientes tocam para ligar para você. Ambos aparecem sob um único status.

O correio de voz é o recurso de contingência usado quando uma chamada recebida pelo WhatsApp é rejeitada ou não é atendida em 20 segundos. Quem liga ouve um anúncio e pode deixar uma mensagem na conversa do WhatsApp. Não se trata de uma transferência ao vivo nem de uma caixa de mensagens separada do ExpressAi.

## Verifique o status

Abra **Settings**, **Automations**, **Voice calls** e localize **Call button & voicemail**. Em **What callers hear** é exibido o anúncio com base no nome, idioma e nome de saudação do seu bot.

- **Not set up yet**: nenhuma configuração foi executada ainda. Verifique se um número está conectado e salve com o atendimento por IA ativado.
- **Setting up…**: a configuração está em execução; o painel é atualizado automaticamente.
- **Active since**: a Meta aceitou o anúncio e o botão de chamada; a data registra essa configuração.
- **Turning off the call button…**: você desativou as chamadas de voz e o botão está sendo removido; o painel é atualizado automaticamente.
- **Failed**: leia o motivo ao lado do status. A operação não é refeita automaticamente.

## Refaça ou altere a configuração

Salve quaisquer alterações no nome de saudação antes de selecionar **Re-apply**. O botão fica indisponível enquanto a configuração ou a desativação estiver em execução, ou enquanto a saudação for diferente do valor salvo. Se a configuração falhar novamente, compartilhe o texto do erro com o suporte, sem incluir credenciais da conta.

Alterar o nome do bot, o idioma ou o número conectado dispara automaticamente um novo anúncio enquanto as chamadas de voz estiverem ativadas. Verifique o status novamente após essas alterações e teste a partir de outra conta. Se a sua própria chave da OpenAI estiver ausente ou deixar de funcionar, um novo anúncio pode falhar; corrija a chave em **Your AI keys**, na página do Billing, e depois selecione **Re-apply**.

Volte para [configuração de voz](/pt-br/voice-calls/setup/) para verificar o fluxo completo de chamadas.