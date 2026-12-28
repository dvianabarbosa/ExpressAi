---
title: O que o assistente do proprietário pode fazer
description: Entenda as ferramentas, ações imediatas e limites de permissão do assistente do proprietário.
translation: generated
source_hash: 76f63a275c6c985837182e49495cd1d9b7cf579138bccfe3f179e7db0833999d
---

O assistente do proprietário responde no painel, em **Ask about your business**, e no telefone que você [vincular a este bot](/pt-br/owner-assistant/link-number/), por texto ou mensagem de voz. Ele é separado do assistente do cliente e trabalha com os dados deste bot e as contas conectadas.

## Peça ajuda

- Consulte pedidos, contatos, notas, documentos, pesquisas, uso do plano e rascunhos do Instagram. A troca do nome de um contato é imediata.
- Peça para responder a um cliente, mudar horários ou preços, enviar ou agendar uma campanha ou publicar no Instagram. Confira o assistente, o texto, os destinatários, a imagem e o horário antes de aprovar. Se a proposta inteira não couber, use o link para o painel.
- Envie uma foto ou um documento pelo WhatsApp e diga como usar o arquivo. Só o último arquivo fica disponível por uma hora naquela conversa. Escolha primeiro o assistente.
- Obtenha uma visão geral do negócio, métricas e as automações disponíveis do bot.
- Leia as configurações de automação compatíveis e altere-as com sua aprovação. As alterações ainda exigem o recurso relevante e configurações válidas.
- Defina um lembrete único para você mesmo, mesmo quando os lembretes diários do cliente estiverem desativados. Se o horário agendado for mais de 24 horas após sua última mensagem no WhatsApp, o envio exige o modelo `owner_reminder` aprovado no idioma do assistente. Sem ele, você receberá o lembrete quando voltar a escrever para o assistente.
- Crie um evento no Google Agenda usando o calendário selecionado para este bot.
- Liste conversas recentes de clientes e leia uma conversa para entender o que aconteceu.
- Leia o conhecimento salvo do site, pesquise na web e inspecione páginas públicas.
- Pesquise e leia e-mails quando a leitura da caixa de entrada estiver habilitada; redija um novo e-mail ou uma resposta para sua aprovação.

Quando uma resposta depende de páginas da web, as fontes do assistente são verificadas automaticamente. Uma afirmação que a página citada não sustenta claramente é listada em **⚠️ Couldn't confirm from the source:** ao final da resposta; verifique essas afirmações antes de agir com base nelas.

Seja específico sobre datas, destinatários e qual configuração alterar. Os horários usam o relógio do negócio; substituições de fuso horário de lembrete, prazo limite de pedidos ou horário de funcionamento podem afetar esse relógio. Peça ao assistente para informar o fuso horário quando o horário for importante.

## Mude como seu assistente responde

Peça a mudança com suas palavras: “às sextas agora fechamos às 18h” ou “seja mais formal”. O assistente mostra cada trecho das instruções antes e depois, e todo o resto fica como está. Seus clientes recebem o texto novo a partir da próxima mensagem, depois que você aprovar.

- **Teste antes.** No painel, selecione **Try it** na proposta e escreva como um cliente. No WhatsApp, pergunte “como você responderia a alguém que pergunta sobre sexta-feira?” para ver até três respostas de exemplo. Os exemplos não são uma garantia e contam para sua cota de IA.
- **Desfaça.** Peça “desfaça a última mudança nas instruções” ou restaure um texto em **Earlier versions** nas [Configurações gerais](/pt-br/settings/general/).
- **Mude algumas configurações.** Com sua aprovação, ele também pode mudar o nome, o idioma, o fuso horário e o [perfil do negócio](/pt-br/settings/business-profile/) do assistente.

Se você editar as instruções enquanto uma proposta aguarda, sua edição prevalece: aprovar a proposta antiga não muda nada, e você pode pedi-la de novo.

## Ele lembra de você

O assistente salva fatos que você conta a ele — seus fornecedores, como você prefere os relatórios, quem é seu contador — e os usa depois sem que você precise pedir. Diga "remember that…" para salvar algo de propósito, ou "forget…" para removê-lo. Para ver ou editar tudo o que foi salvo, abra **Conversations**, selecione sua conversa de proprietário e use o painel **Memory**, assim como na [memória do cliente](/pt-br/conversations/customer-memory/).

A memória tem os mesmos limites da memória do cliente (até 20 fatos). `/reset`, **Reset chat memory** e desvincular o número a apagam. Ela pertence à conversa do proprietário vinculada: se você vincular um telefone diferente, o assistente começa com uma memória vazia.

## Responda a visitantes do site

Se o widget de chat do seu site estiver conectado por meio da [API de chat web](/pt-br/developers/rest-api/), um visitante que pedir para falar com uma pessoa chega até você aqui. Cada mensagem de visitante chega como **🌐 Web #CODE · name**, em que o código diferencia os visitantes. Para responder, **swipe-reply** a essa mensagem no WhatsApp: sua resposta vai direto para a janela de chat do visitante e o assistente não a vê. Uma mensagem que você envia sem citar a mensagem de um visitante vai para o assistente normalmente.

Fora da janela de 24 horas do WhatsApp, você recebe um alerta por visitante em vez disso, e as mensagens retidas chegam na próxima vez que você escrever para o bot. Cada visitante também aparece em **Conversations** com um selo **Web**, para que você também possa responder pelo painel.

## Trabalhe em segundo plano

Para algo maior do que uma única resposta — uma pesquisa longa de fornecedores, a leitura de uma semana de conversas, a comparação de vários sites — o assistente dirá que está trabalhando nisso em segundo plano e escreverá de volta na mesma conversa quando terminar. Pergunte "how is it going?" a qualquer momento, ou peça para cancelar.

## Respeite os limites

Ler informações, agendar seu lembrete e criar um evento no calendário são executados diretamente. E-mails, alterações de automação, alterações e cancelamentos no calendário, novos conhecimentos e mudanças nas instruções ou configurações aguardam sua aprovação. Use o painel para entrar nas contas, vincular números, gerenciar a cobrança e criar chaves. Nunca cole senhas ou chaves no chat. Você pode aprovar a exibição dos nomes das chaves ou a revogação de uma chave. Há um limite de segurança de 200 interações de IA do proprietário por dia; pesquisas podem demorar mais do que uma conversa comum.

O assistente não pode usar um número de telefone pesquisado para contato frio pelo WhatsApp. O WhatsApp exige opt-in prévio, e as mensagens do Instagram só podem responder a conversas iniciadas pela outra pessoa. Um nome de usuário público não é permissão nem um destino de API para DMs não solicitadas.

Consulte [confirmações e comandos](/pt-br/owner-assistant/confirmations-and-commands/) e [e-mail e alertas](/pt-br/owner-assistant/email-and-alerts/).