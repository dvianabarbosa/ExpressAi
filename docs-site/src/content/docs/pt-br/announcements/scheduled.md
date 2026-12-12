---
title: Agendar Anúncios Recorrentes
description: Envie um anúncio salvo do WhatsApp em dias da semana selecionados e revise cada execução.
translation: generated
source_hash: c0f0f931c6bd01a26ea2e0f9eb3972007af5091305457dc939f0faaad6827e3c
---

Anúncios agendados repetem um template salvo, um público e um conjunto de valores. Eles são agendamentos semanais recorrentes, não um seletor de data único.

## Antes De Começar

Seu assistente precisa ter o WhatsApp conectado, um template aprovado e a automação **Scheduled announcements** disponível. Confirme a permissão de marketing e o fuso horário pretendido antes de ativar um agendamento.

## Passos

1. Abra **Settings**, **Automations**, depois configure **Scheduled announcements**.
2. Escolha **+ New schedule** e dê a ele um **Name** reconhecível.
3. Selecione o template, preencha todas as variáveis e revise a prévia.
4. Defina **Days of the week**, **Send time** e **Timezone**. Verifique o fuso horário explicitamente; o novo formulário começa com `Europe/Madrid`.
5. Escolha **All subscribed contacts (including future ones)** ou **Only the selected contacts**. O primeiro público se expande conforme novas conversas elegíveis aparecem.
6. Ative **Active** e escolha **Save schedule**. Edite-o depois para desmarcar **Active** e salve quando quiser pausá-lo.

## Resultado E Limites

Cada execução usa os valores salvos e aparece nos relatórios de anúncios quando despachada. O envio acontece após o horário escolhido em uma verificação periódica, não necessariamente no minuto exato, e no máximo uma vez por dia local agendado.

Descadastros e conversas ocultas são excluídos no momento do envio; pausar ou silenciar sozinho não exclui um cliente. O modo férias suprime anúncios agendados. **Last sent** não é prova de que todo destinatário recebeu a mensagem.

## Próximos Passos

Revise [relatórios de entrega e regras de público](/pt-br/announcements/send/) e [modo férias](/pt-br/automations/vacation-mode/).