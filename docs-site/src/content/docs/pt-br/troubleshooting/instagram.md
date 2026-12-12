---
title: Corrigir problemas do Instagram
description: Separe falhas de conexão do Instagram, mensagens diretas e publicação.
translation: generated
source_hash: 778606c63c50036fbb1d39872df2193fe2287bde0bbd83983882e43cda35a9a1
---

Primeiro identifique o que falhou: conectar a conta, responder a uma DM, gerar arte ou publicar uma postagem salva. Isso usa permissões diferentes e pode falhar de forma independente.

## Conexão e mensagens diretas

Verifique a conta do Instagram conectada ao bot e use uma conta profissional compatível. Reconecte se o acesso foi revogado, a conta mudou ou a Meta solicita nova autorização. Conceda as permissões solicitadas para os recursos que você pretende usar; um perfil visível sozinho não comprova que o acesso a mensagens ou publicação funciona.

Teste enviando uma nova DM a partir de uma conta diferente. O assistente não consegue pesquisar um perfil público e iniciar uma conversa não solicitada. A API do Instagram só pode responder em uma conversa iniciada pela outra pessoa, sujeita às restrições de mensagens da Meta.

Em uma configuração de desenvolvimento ou apenas para testadores na Meta, estar listado como testador nem sempre é suficiente: a conta convidada precisa aceitar o convite, e o acesso ao app não aprovado ainda pode excluir clientes comuns. Peça ao suporte para verificar o modo do app e a aprovação de permissões se os testes funcionarem apenas para contas selecionadas. Não adicione clientes como testadores como solução alternativa de produção.

## Instagram Lab

Se **Generate post** estiver indisponível, verifique o aviso de disponibilidade do Lab e o contador mensal de gerações. A publicação de postagens existentes e a geração de novas artes são operações separadas. Se a geração falhar, use **Retry** quando oferecido e aguarde o resultado.

Para falha de publicação, leia **Instagram refused it:**, verifique a conta conectada e as permissões de publicação, e salve as edições pendentes antes de tentar novamente. As exportações retocadas devem ser JPEG, com exatamente 1080 por 1350 pixels e no máximo 8 MB. Verifique o Instagram após um resultado de publicação incerto antes de enviar novamente.

Consulte [Instagram connection](/pt-br/getting-started/connect-instagram/) e [scheduling and publishing](/pt-br/instagram-lab/schedule-and-publish/). Relate a etapa que falhou, horário, status e erro, sem tokens de acesso ou DMs privadas.