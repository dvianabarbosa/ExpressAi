---
title: Criar uma pesquisa de satisfação do cliente
description: Publique uma pesquisa do WhatsApp que os clientes abrem diretamente do seu chat.
translation: generated
source_hash: 3b8652150b50f7b32c6aeb4304ec95c1ae375acc608d1d43d18fe07ccd0cd03c
---

**Pesquisa de satisfação do cliente** envia um formulário do WhatsApp dentro do chat quando um cliente digita o comando escolhido. Você cria as perguntas no ExpressAi em vez de montar o formulário separadamente na Meta.

## Antes de começar

Conecte o WhatsApp e certifique-se de que as pesquisas estejam disponíveis para o assistente. Para receber respostas por e-mail, configure uma integração de envio de e-mail e seu e-mail de notificação em **Settings**, **General**.

## Passos

1. Abra **Settings**, **Automations**, depois **Customer survey** e escolha **+ New survey**.
2. Digite um nome e um **Trigger command** exclusivo, como `/encuesta`.
3. Escreva o texto do botão, o cabeçalho opcional e a mensagem que convida o cliente a abrir o formulário.
4. Adicione perguntas, escolha os tipos delas e marque as perguntas obrigatórias. Coloque cada opção em sua própria linha.
5. Ative a pesquisa e escolha **Save & publish**. Confirme que ela foi publicada.
6. Envie o comando exato a partir de um chat de teste com um cliente, preencha o formulário e verifique a conversa para ver as respostas.

## Resultado e limites

Use até oito perguntas. Perguntas de escolha precisam de 2 a 20 opções, cada uma com até 30 caracteres. Uma pesquisa vazia pode ser salva, mas não é publicada.

Os clientes recebem um agradecimento após o envio. Editar as perguntas republica o formulário; desativar mantém a pesquisa para uso posterior, enquanto excluir a encerra definitivamente. Se o menu de comandos parecer desatualizado, digite o comando completo diretamente. As pesquisas são exclusivas do WhatsApp.

## Próximos passos

Revise as respostas na [caixa de entrada](/pt-br/conversations/inbox/) ou explore outras [automations](/pt-br/automations/).