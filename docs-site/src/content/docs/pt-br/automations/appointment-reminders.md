---
title: Ativar Lembretes de Compromisso
description: Lembre os clientes antes de uma reserva feita no chat e, opcionalmente, espelhe-a no Google Calendar.
translation: generated
source_hash: 7651b31a12918fc9d717446fe4983ebc2e890d17a6d07d139816ac107a750fd2
---

**Lembretes de compromisso** salva reservas com data feitas com o assistente e envia um lembrete antes do compromisso, entrega ou visita.

## Antes de Começar

A automação deve estar disponível para o seu assistente e o WhatsApp deve estar conectado. O Google Calendar é opcional: conecte-o se quiser que as reservas sejam copiadas para o calendário escolhido. Isso não transforma todos os eventos existentes do Google Calendar em um lembrete para o cliente.

## Passos

1. Abra **Settings**, **Automations**, depois **Appointment reminders**.
2. Selecione **Enabled** e defina **Remind hours before**. Escolha entre 1 e 168 horas; o padrão é 24.
3. Escolha um **Reminder template** aprovado e verifique **Template language**.
4. Preencha **Template variables** na ordem do template. Os valores suportados incluem `{{name}}`, `{{summary}}` e `{{when}}`, separados por vírgulas.
5. Escolha **Save Changes**.
6. Faça uma reserva de teste no WhatsApp com uma data e hora claras. Verifique a confirmação do assistente e, se conectado, o calendário selecionado.

## Resultado E Limites

Um template aprovado permite lembretes fora da janela de 24 horas do cliente. Sem um, os lembretes só podem alcançar clientes recentemente ativos. Conversas pausadas são ignoradas, e lembretes não são enviados para compromissos que já passaram.

Desativar a automação interrompe os envios pendentes enquanto ela estiver desativada. O modo de férias não suprime automaticamente os lembretes de compromisso para reservas existentes. Mantenha o fuso horário do seu negócio e qualquer fuso horário específico do lembrete consistentes.

## Próximos Passos

Compare [lembretes solicitados pelo cliente](/pt-br/automations/daily-reminder/) e revise o [modo de férias](/pt-br/automations/vacation-mode/).