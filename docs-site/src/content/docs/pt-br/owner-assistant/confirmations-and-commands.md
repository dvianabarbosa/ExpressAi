---
title: Confirmações e comandos
description: Aprove ou recuse o que o assistente propõe e use os comandos de chat do proprietário.
translation: generated
source_hash: e532504ca073359913bf59815eeaae0f68961e4d27c5d4cabe08c74bbe2a191f
---

Algumas ações só são executadas depois que você as aprova: enviar ou responder e-mails, alterar ou cancelar um evento do calendário, alterar uma automação, adicionar algo ao conhecimento do assistente e alterar ou restaurar suas instruções ou configurações. A regra é a mesma no WhatsApp e no painel, e não é possível desativá-la pedindo ao assistente.

Uma tarefa em segundo plano nunca envia nada por conta própria: ela relata rascunhos e descobertas quando retorna uma resposta, e o envio ainda precisa dessa mesma aprovação.

## Aprovar ou recusar

O assistente mostra exatamente o que vai acontecer, com dois botões: **Approve** e **Decline**. Cada par pertence a uma única ação, então várias podem aguardar ao mesmo tempo. Uma ação é executada no máximo uma vez e expira após 7 dias.

No WhatsApp, você também pode digitar a resposta quando há uma única ação aguardando e ela foi mostrada há menos de 10 minutos: exatamente `YES`, `SI` ou `SÍ` aprova, e exatamente `NO` recusa. Caso contrário, o assistente mostra os botões novamente. Qualquer outra mensagem, como `sí, mándalo`, é tratada como uma mensagem normal: nada é executado e a ação continua aguardando.

Uma mensagem de voz pode pedir algo, mas nunca aprova nem recusa.

Verifique a mensagem de resultado, não apenas a proposta. O assistente mantém um registro do que foi executado, do que você recusou e do que expirou, mesmo após uma redefinição da memória do chat.

## Comandos do proprietário

- `/bot`: retoma conversas pausadas elegíveis para este bot. Ele ignora contatos pausados pela lista de contatos silenciados.
- `/bot <number>`: retoma a conversa desse número e remove o silenciamento da entrada de contato correspondente. Substitua o espaço reservado pelo número completo, incluindo o código do país.
- `/reset`: recusa todas as ações aguardando neste chat e redefine a memória conversacional do assistente do proprietário, incluindo fatos salvos. As mensagens e o histórico de ações permanecem; isso não desfaz um email ou evento de calendário.

Esses comandos exigem o número do proprietário vinculado. **Redefinir memória do chat** em **Acesso administrativo do WhatsApp** fornece a alternativa de redefinição pelo painel. Novos eventos de calendário e lembretes para você são executados sem aprovação; formule esses pedidos com cuidado.

Consulte [pausar e retomar](/pt-br/conversations/pause-and-resume/) para o comportamento de controle manual e de contatos silenciados.