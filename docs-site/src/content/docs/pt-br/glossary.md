---
title: Glossary
description: Common ExpressAi terms for conversations, payments, channels and integrations.
translation: generated
source_hash: 035b2ea0dac5567f89c53e04ec7693ed1fd8f35b370ce6b717498beb027e505d
---

## Assistentes e conversas

- **Bot / assistente**: um assistente de negócio com suas próprias configurações, canais, conhecimento e integrações.
- **Owner assistant**: o chat de administração disponível para o número pessoal do WhatsApp vinculado a um bot. Não é o assistente do cliente.
- **Conversa / thread**: mensagens trocadas com um contato em um canal (WhatsApp, Instagram ou chat do site). Threads em canais diferentes não compartilham memória do cliente.
- **Memória do proprietário**: fatos que o owner assistant salvou sobre você, na sua thread de proprietário. Resetar e desvincular os apagam.
- **Memória do cliente**: fatos salvos sobre o cliente daquela thread. Resetar a memória os apaga; marcar um pedido como entregue os mantém.
- **Pausado**: mensagens recebidas podem ser registradas enquanto as respostas automáticas estão paradas.
- **Contato silenciado**: uma entrada no diretório que silencia a automação do WhatsApp para aquele número, mesmo antes da primeira mensagem. Não é um bloqueio de chamada de voz.
- **Handoff**: pedir que uma pessoa assuma ou faça o acompanhamento, não uma transferência telefônica ao vivo.

## Canais e comércio

- **Janela de atendimento**: as 24 horas do WhatsApp após uma mensagem recebida do cliente, durante as quais respostas de formato livre são permitidas.
- **Modelo**: um formato de mensagem do WhatsApp aprovado pela Meta; no Instagram Lab, um layout visual. São recursos diferentes.
- **Chat do site**: um visitante do site encaminhado a você pela API; respondido por uma pessoa, nunca pelo assistente.
- **Botão de chamada**: o botão do WhatsApp para ligar para o número do seu negócio; adicionado quando você ativa as chamadas de voz e removido quando você as desativa.
- **Coexistência**: usar um número elegível do aplicativo WhatsApp Business ao lado da conexão da API.
- **Catalog / ID do varejista**: a coleção de produtos da Meta e o identificador estável de um produto.
- **Checkout**: a página de pagamento do Stripe para um pedido. Um checkout criado não é um pagamento confirmado nem um pedido entregue.
- **Stripe Connect**: a conexão para receber pagamentos de clientes, separada da sua assinatura do ExpressAi.

## Integrações

- **Capacidade**: um recurso habilitado para um bot; nem toda capacidade decorre automaticamente do plano de assinatura.
- **Orçamento de IA**: a cota mensal do plano gratuito para trabalho de IA (USD 2); quando ela se esgota, a IA pausa até o dia 1º.
- **Chave de API**: um segredo que autoriza requisições públicas à API para um bot.
- **Webhook**: um evento assinado que o ExpressAi envia ao seu receptor HTTPS.
- **Fuso horário**: o relógio do negócio usado para interpretar horários; alguns recursos têm sua própria substituição.

Continue com [capacidades do owner assistant](/pt-br/owner-assistant/capabilities/) ou a [referência da API REST](/pt-br/developers/rest-api/).