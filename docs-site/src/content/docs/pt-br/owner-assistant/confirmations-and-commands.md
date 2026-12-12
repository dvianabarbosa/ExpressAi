---
title: Confirmações e comandos
description: Confirme ações de email com exatidão, cancele com segurança e use os comandos de chat do proprietário.
translation: generated
source_hash: a4c88e30577017cd316be0b157b7b09381c0a3a38837b534138570a98bea1081
---

Envios e respostas de email ficam pendentes de aprovação em vez de serem enviados imediatamente. Só pode haver uma ação pendente em uma conversa do proprietário, e ela expira após 10 minutos. Um novo rascunho substitui a ação anterior.

Uma tarefa em segundo plano nunca envia nada por conta própria: ela relata rascunhos e descobertas quando retorna uma resposta, e o envio — de email ou de outro tipo — ainda passa por esse mesmo fluxo de ação confirmada no chat.

## Confirmar ou cancelar

Para executar uma ação pendente ativa, sua próxima mensagem deve conter exatamente `YES`, `SI` ou `SÍ`. A comparação ignora maiúsculas/minúsculas e espaços em branco ao redor. Palavras, pontuação ou emojis adicionais não contam. Por exemplo, `sí, mándalo` cancela; o português `SIM` não é aceito.

Qualquer outra coisa cancela a ação pendente. O assistente informa o cancelamento e pode então responder à nova mensagem, mas o rascunho antigo não é enviado. Se a ação expirou, peça um novo rascunho e aprove esse. Um YES sem uma ação pendente ativa não pode autorizar um rascunho antigo.

Verifique a resposta de execução, não apenas o email proposto anteriormente. O assistente mantém evidências de ações executadas, canceladas, substituídas e expiradas, mesmo após uma redefinição da memória do chat.

## Comandos do proprietário

- `/bot`: retoma conversas pausadas elegíveis para este bot. Ele ignora contatos pausados pela lista de contatos silenciados.
- `/bot <number>`: retoma a conversa desse número e remove o silenciamento da entrada de contato correspondente. Substitua o espaço reservado pelo número completo, incluindo o código do país.
- `/reset`: cancela uma ação pendente e redefine a memória conversacional do assistente do proprietário, incluindo fatos salvos. As mensagens e o histórico de ações permanecem; isso não desfaz um email ou evento de calendário.

Esses comandos exigem o número do proprietário vinculado. **Redefinir memória do chat** em **Acesso administrativo do WhatsApp** fornece a alternativa de redefinição pelo painel. Alterações comuns de automação, eventos de calendário e lembretes do proprietário não exigem confirmação por YES; formule os pedidos com cuidado.

Consulte [pausar e retomar](/pt-br/conversations/pause-and-resume/) para o comportamento de controle manual e de contatos silenciados.

translation: generated