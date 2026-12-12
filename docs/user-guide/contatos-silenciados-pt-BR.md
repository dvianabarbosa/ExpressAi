# Contatos silenciados e sincronização com o celular

> Guia para clientes, em português do Brasil. Versão HTML (a mesma que vai para o cliente):
> `docs/user-guide/contatos-silenciados-pt-BR.html`.

Como impedir que o bot responda sua família, seus amigos e seus fornecedores, e como deixar
que a agenda do seu celular faça isso por você.

## O que é um contato silenciado

Um contato silenciado é um número para o qual o bot **nunca responde automaticamente**. Se essa
pessoa escrever, a mensagem aparece normalmente no painel, você pode ler e responder à mão, mas
nenhuma resposta automática sai. Ela também não recebe lembretes nem envios em massa.

Isso vale desde a primeira mensagem. Não é preciso esperar a pessoa escrever para pausar a
conversa: o número já entra silenciado.

## Onde fica

No painel do ExpressAi, abra o bot e vá em **Configurações › Geral › Contatos**. Ali você vê a
lista, adiciona números à mão e liga a sincronização com o celular. Cada mudança é salva na
hora, sem precisar clicar em Salvar.

Cada contato mostra o nome (ou o número), uma etiqueta de origem e a caixa "Silenciado":

- `celular`: o contato veio da agenda do seu telefone.
- `manual`: foi digitado no painel.

## Manter em sincronia com os contatos do meu celular

Essa opção só aparece em bots que usam o mesmo número no aplicativo WhatsApp Business do celular
e no ExpressAi. Ela vem **desligada** por padrão.

Quando ligada, todo contato que você **criar ou editar** na agenda do celular entra na lista do
bot já silenciado. A ideia é simples: quem está na sua agenda geralmente não é cliente. O bot
fica quieto para essas pessoas, e você desmarca as poucas que são clientes de verdade.

## O que acontece quando você salva um contato no celular

1. **O WhatsApp avisa o ExpressAi.** Em poucos segundos, o novo contato chega ao painel.
2. **O número entra na lista, marcado como Silenciado**, com a etiqueta `celular`. Se a pessoa
   já tinha uma conversa com o bot, a conversa é pausada na hora.
3. **Se a pessoa escrever, o bot não responde.** A mensagem fica registrada no painel, com o
   aviso "Contato silenciado", para você responder à mão se quiser.
4. **Você recebe um aviso no seu WhatsApp.** O resumo de atividade do bot inclui uma linha
   dizendo que um contato silenciado escreveu.

Editar um contato que já existia na agenda tem o mesmo efeito de criar um novo: ao salvar, ele
entra na lista silenciado.

> **Atenção: contatos antigos.** Ligar a opção **não importa a agenda inteira** de uma vez, na
> maioria dos casos. O WhatsApp permite uma única importação completa por número, e ela
> normalmente já foi usada quando o número foi conectado. Quando isso acontece, o painel mostra
> o aviso "a lista existente não pôde ser baixada".
>
> A partir daí só chegam contatos **novos ou editados**. Para silenciar alguém que já estava na
> agenda, abra o contato no celular e salve. Para silenciar vários de uma vez, digite os
> números à mão no painel.

## Como fazer o bot voltar a responder alguém

| Onde | O que fazer |
|---|---|
| Configurações › Contatos | Desmarque a caixa "Silenciado" ao lado do número. A conversa é retomada na hora. |
| Conversas | Abra a conversa e clique em **Retirar silêncio e retomar**. |
| Seu WhatsApp | Envie ao bot `/bot +5511998765432` com o número da pessoa. |
| Celular | Apague o contato da agenda. O bot volta a responder esse número. |

O comando `/bot` sozinho, que retoma todas as conversas pausadas, **não mexe** nos contatos
silenciados. Eles só voltam quando você decide, um a um.

## O que a sincronização não faz

- **Não altera a agenda do celular.** A sincronia é só de ida: do celular para o ExpressAi.
  Silenciar, renomear ou apagar um contato no painel não muda nada no seu telefone.
- **Não mexe nos contatos digitados à mão.** O que você adicionou no painel continua igual,
  mesmo que apague a pessoa do celular.
- **Não importa planilhas nem Google Contatos.** Por enquanto, só agenda do celular e digitação
  no painel.
- **Não bloqueia ligações.** Um contato silenciado que ligar para o número ainda é atendido pelo
  atendente de voz.

## Perguntas frequentes

**Liguei a opção. Minha mãe, que já estava na agenda, vai parar de receber respostas do bot?**
Só depois que você abrir o contato dela no celular e salvar, ou adicionar o número à mão no
painel. Contatos que já estavam na agenda antes de ligar a opção não chegam sozinhos, a não ser
que a importação completa ainda esteja disponível para o seu número.

**Um cliente está na minha agenda e entrou silenciado. E agora?**
Desmarque "Silenciado" ao lado do nome dele em Configurações › Contatos. Ele fica na lista, mas
o bot volta a responder. O celular não vai silenciá-lo de novo, a menos que você apague o
contato e crie outro.

**Desliguei a sincronização. Os contatos somem?**
Não. Os contatos que já entraram continuam na lista, com o mesmo estado. Só param de chegar
novidades do celular.

**Salvei um contato e ele não apareceu no painel.**
Espere um minuto e recarregue a página. Se continuar sem aparecer, confira se a opção está
ligada e se o bot usa o mesmo número do aplicativo do celular. Se estiver tudo certo, avise o
suporte com o horário em que salvou o contato.

---

ExpressAi · Guia do painel · Setembro de 2026
