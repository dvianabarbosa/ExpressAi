---
title: Modelos de mensagem do WhatsApp
description: Crie e revise modelos aprovados pela Meta para anúncios e mensagens fora da janela de atendimento.
translation: generated
source_hash: 4c4daeec3fac8ddaf88e58913b40c28dee731ee444e0df9a1da413e52b0f8206
---

Um modelo é um formato de mensagem revisado pela Meta. O WhatsApp exige um modelo aprovado para enviar mensagens a um cliente fora da janela de 24 horas após a última mensagem dele. A aprovação não substitui o consentimento para receber marketing, e o envio de modelos pode gerar cobranças da Meta.

## Preparar e enviar

1. [Conecte o WhatsApp](/pt-br/getting-started/connect-whatsapp/) e abra **Settings**, depois **Templates**. Confirme se a Conta Comercial do WhatsApp exibida pertence a este assistente. Se a conta estiver ausente ou incorreta, resolva a conexão antes de criar modelos.
2. Em **Create a template**, digite um nome usando letras minúsculas, dígitos e underscores. Escolha a categoria e o idioma adequados.
3. Escreva o corpo da mensagem. Use variáveis numeradas como `{{1}}` e `{{2}}` somente onde o envio fornecerá um valor, e informe os valores de exemplo solicitados para a revisão da Meta.
4. Adicione um cabeçalho opcional de texto ou imagem, rodapé e botões de resposta rápida. O formulário suporta até três botões, cada um com no máximo 25 caracteres. Inclua um botão de cancelamento de inscrição para marketing.
5. Envie o formulário e verifique a lista. Use **Refresh** para obter o status de revisão mais recente, em vez de presumir que o envio significa aprovação.

## Modelos de código único

Escolha a categoria **Authentication** para enviar códigos de login ou verificação a partir do seu próprio software. O WhatsApp escreve a mensagem por conta própria ("*código* é seu código de verificação…"), então o formulário solicita apenas:

- **Validade do código (minutos, 1–90)**, exibida ao destinatário como uma nota de expiração.
- **Rótulo do botão de copiar código**, com até 25 caracteres; deixe em branco para usar o padrão do WhatsApp.
- **Adicionar a recomendação de segurança**, que inclui a frase do WhatsApp "não compartilhe este código".

Esses modelos são enviados por meio da [API de mensagens de modelo](/pt-br/developers/rest-api/), não a partir de anúncios. A edição de um modelo de **Authentication** pelo painel ainda não é suportada: crie um novo com um nome diferente.

## Revisar e usar

Modelos pendentes devem aguardar a decisão da Meta. Modelos rejeitados precisam de correção; revise o motivo exibido quando disponível. Após a aprovação, selecione o modelo no anúncio ou automação relevante e forneça suas variáveis. Criar o modelo não agenda nem envia uma campanha.

Você pode editar um modelo existente, mas o nome e o idioma não podem ser alterados. Salvar envia a edição para revisão; a versão aprovada atual continua sendo usada até que a edição seja aprovada. Excluir um modelo pode quebrar automações que ainda fazem referência a ele, portanto atualize essas seleções primeiro.

Teste em um destinatário que tenha optado por receber mensagens antes de um envio mais amplo. Continue com [anúncios](/pt-br/announcements/send/), [anúncios agendados](/pt-br/announcements/scheduled/), e [cancelamento de marketing](/pt-br/conversations/marketing-opt-out/).