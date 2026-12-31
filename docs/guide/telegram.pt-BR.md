<p align="right"><a href="telegram.md">ENG</a> | <strong>PT</strong></p>

# Canais do Telegram

[← Voltar ao README](../../README.pt-BR.md)

## TL;DR

- **Como:** crie um bot no **@BotFather**, cole o token em **Channels**, escolha o assistant e clique em **Activate**. Não precisa de endereço público.
- **Cuidado:** sem um **grupo obrigatório**, qualquer pessoa que encontrar o bot é respondida, e cada mensagem usa o modelo.
- **Também aqui:** as listas **Playground** e **API**, que mostram o que cada run fez.

---

Um canal conecta um bot do Telegram a um assistant, sem Node-RED nem outra ferramenta no meio. Abra **Channels** no cabeçalho do chat: cada canal é um fluxo de três etapas (**1. Message**, **2. Run**, **3. Output**), e toda mensagem recebida aparece na lista com o estado de cada etapa.

1. No Telegram, fale com o **@BotFather**, envie `/newbot` e copie o token.
2. Em **Channels**, crie um canal com o token e um assistant e clique em **Activate**. Escreva para o bot: a mensagem aparece na tela, e a resposta, no Telegram.
3. Opcional: clique em **1. Message** e defina um **grupo obrigatório**, para que só os participantes dele sejam respondidos. Adicione o bot ao grupo como administrador e use o id do grupo (um número negativo, `-100...` em supergrupos) ou, em um grupo público, `@nome`. Sem um grupo, qualquer pessoa que encontrar o bot é respondida, e cada mensagem usa o modelo.

Os tokens dos bots são cifrados com uma chave que o servidor gera junto com o primeiro canal e guarda em `secrets.key`, no diretório de dados (`AGENT_DATA_DIR`). Guarde esse arquivo junto dos dados: sem ele, todos os tokens de bot precisam ser digitados de novo, e o canal mostra o que falta. Para manter a chave fora do diretório de dados, como com PostgreSQL numa plataforma cujo disco se perde a cada deploy, copie o conteúdo de `secrets.key` para `AGENT_SECRETS_KEY`, que passa a valer no lugar dele.

Como funciona:

- **Só chamadas de saída** (long polling): não é preciso endereço público nem webhook. Só mensagens privadas são respondidas: texto e, quando ligados, áudio, imagens e PDF.
- **Uma thread por contato**, mantida entre as mensagens. Escolher outro assistant em **2. Run** começa uma nova com cada contato, porque na antiga o modelo tende a continuar como o assistant anterior; as threads antigas ficam guardadas. As mensagens do mesmo contato são respondidas uma de cada vez, em ordem; um contato não espera pelo outro.
- **Escolha da thread:** **2. Run** lista os contatos, e cada um pode continuar em outra thread, como uma em que você já enviou um PDF pelo playground, ou começar uma nova. Vale a partir da próxima mensagem. O contato pode receber qualquer informação que esteja na thread escolhida, por isso uma thread com a conversa de outro contato é recusada. Depois da retenção (`AGENT_CHANNELS_RETENTION`), só a thread atual de cada contato é reconhecida como dele.
- **Formatação:** negrito, itálico, código, títulos, listas, citações e links escritos em Markdown aparecem com a formatação do Telegram; tabelas continuam como texto.
- **Digitando:** o contato vê "digitando…" enquanto o assistant responde; desligue em **1. Message**.
- **Áudio, imagens e PDF:** desligados até você ligar (veja abaixo).
- **Sem resposta** (run com falha, cancelada ou expirada): o contato recebe o texto de falha do canal, nunca o erro técnico, que fica na tela. Desligue em **3. Output** para não enviar nada. Uma resposta cortada pelo limite de tokens é enviada como está.
- **Stop** para uma mensagem em espera ou em execução: o modelo para de escrever e o texto já gerado não é enviado. **Retry** repete só o que falhou: a entrega ou a run (só na última mensagem do contato).
- **Log da run:** clicar numa mensagem abre, na linha dela, o que a run fez: cada chamada ao modelo (tempo, tokens) e as tools que ela pediu, com tipo, tempo, argumentos e resultado. Uma tool de fluxo mostra também os nós por onde passou, com a entrada e a saída de cada um. Enquanto a run anda, o log se atualiza.
- **Tools do cliente:** a run espera em `requires_action`, e um programa ou a tela envia os resultados. Sem eles em `AGENT_CHANNELS_CLIENT_TOOL_WAIT` (30 segundos), o modelo é avisado de que a tool não está disponível e continua, para o contato não ficar esperando. Para responder à mão pela tela, use um tempo maior. Para uma tool que sempre responde num canal, use um [fluxo de tool](tool-flows.pt-BR.md).
- **Playground:** veja [abaixo](#playground).
- **Restart:** com `AGENT_STORE=postgres`, as mensagens em espera são respondidas depois. Com `memory`, os canais são mantidos (`channels.json`), mas contatos e mensagens se perdem junto com as threads. O Telegram guarda as mensagens não recebidas por até 24 horas.
- **Um servidor por bot:** dois servidores consultando o mesmo bot entram em conflito, e o canal mostra o erro.

**Áudio, imagens e PDF.** Cada canal escolhe o que lê e com quais modelos:

| Etapa | Opção | Modelo |
| --- | --- | --- |
| **1. Message** | **Understand audio**: mensagens de voz e arquivos de áudio são transcritos, e a transcrição é a mensagem | `openai:...`, por exemplo `openai:gpt-4o-mini-transcribe` |
| **1. Message** | **Read images**: o assistant recebe a legenda, o texto que está na imagem e uma descrição curta, não a imagem, então ele não precisa de visão | qualquer `provedor:modelo` configurado que leia imagens |
| **1. Message** | **Read PDF**: o assistant recebe a legenda e o texto do documento | nenhum para páginas com texto; páginas escaneadas usam o modelo de imagem, uma chamada por página |
| **1. Message** | **Keep the files received**: o original pode ser ouvido ou aberto na tela | nenhum |
| **3. Output** | **Answer in audio**: nunca (padrão), só para quem envia áudio, ou sempre. O texto sempre vai primeiro | `openai:...` e uma voz, por exemplo `openai:gpt-4o-mini-tts` e `alloy` |

- **Limites:** áudio até `AGENT_CHANNELS_MAX_AUDIO` (10 minutos) e 20 MB; imagens (fotos e arquivos PNG, JPEG e WebP) até 5 MB; PDF como em [Arquivos no chat](sync-api.pt-BR.md#arquivos-no-chat). Respostas com mais de 4096 caracteres vão só em texto. Cada foto de um álbum é uma mensagem separada.
- **Custo:** cada transcrição, imagem e voz é uma chamada paga, além da run. Cada uma é um `media_call` em `GET /audit/events`.
- **Privacidade:** áudio, imagens e páginas escaneadas vão para o provedor do modelo escolhido. O servidor guarda só o texto extraído, a menos que **Keep the files received** esteja ligado: nesse caso, os arquivos ficam no armazenamento até a mensagem deles ser apagada (`AGENT_CHANNELS_RETENTION`, ou junto com o canal ou a thread). As respostas em voz nunca são guardadas.
- **Falhas:** um arquivo que não pôde ser lido envia o texto de falha, e **Retry** o lê de novo. Se só a voz falhar, o contato já tem o texto, e o motivo aparece na tela.

**Como migrar um bot do Node-RED:** teste o canal primeiro com um bot separado. Depois, desligue o flow que usa o bot real e ative o canal com o token dele. Se o flow usava webhook, a tela pergunta antes de substituí-lo; se usava polling, desligue o flow primeiro, ou os dois disputam as mensagens. Os contatos começam threads novas. Para voltar, desative o canal e ligue o flow de novo.

## Playground

O item **Playground**, em violeta no topo da lista de canais, mostra o que foi enviado no chat, mais recente primeiro, como um canal mostra as mensagens dele: cada mensagem é uma run com o mesmo assistant e as mesmas tools. Cada linha tem o input numa caixa violeta (com quantas imagens e arquivos vieram junto), o assistant, a hora, o status da run, o modelo, as tools chamadas (falhas em vermelho, ou "no tools") e o começo da resposta ou o erro. Clicar numa linha abre o log da run, com argumentos, resultado e tempo de cada tool e, num fluxo, os nós dele. Filtre por assistant no topo; a lista se atualiza enquanto está aberta. Uma run esperando uma tool do cliente avisa: envie o resultado no chat, não aqui. Serve para conferir se uma mensagem chamou as tools certas e se elas funcionaram. Só o chat do playground fica aqui: um `POST /chat` que um programa faz com uma chave de `AGENT_API_KEYS` aparece em **API**. As mensagens enviadas antes de existir a lista **API** continuam aqui, inclusive as de programas, porque não gravavam a chave.

## API

O item **API**, em azul abaixo do **Playground**, mostra as runs que programas criaram, mais recente primeiro: todo `POST /chat` feito com uma chave de `AGENT_API_KEYS` e toda run do `/v1` (o SDK da OpenAI, n8n, Node-RED, qualquer cliente HTTP), qualquer que seja a chave. As linhas são as do **Playground**, com o mesmo log e o mesmo **Stop**, e cada uma diz também qual API foi chamada (`/chat` ou `/v1`) e qual chave: o final do hash dela, ou `playground key` para um script que usa a chave mostrada em **Configuration** › **API key**. Uma run do `/v1` responde a todas as mensagens do usuário adicionadas desde a última resposta: a linha mostra a última e, quando houve mais, quantas vieram antes ("+2 messages"); abrir a linha mostra essas mensagens acima da última. Filtre por chave e por assistant no topo. Uma run esperando uma tool do cliente espera o programa, que envia o resultado (`/tools/result` ou `submit_tool_outputs`). As runs do `/v1` criadas antes dessa lista não aparecem.

A chave nunca aparece, só os 12 primeiros caracteres do SHA-256 dela, como na [auditoria](configuration.pt-BR.md#auditoria). Para saber qual programa é um hash, calcule o hash da chave dele:

```bash
printf %s "$KEY" | sha256sum | cut -c1-12
```

A lista termina nesses 12 caracteres; a tela mostra os 6 últimos.

### Calls

Abrir uma linha mostra também **Calls**, acima do log: o que o programa fez em volta da run, mais antigo primeiro, uma linha por chamada com a hora, o método, a rota (sem a parte da thread), o status HTTP (vermelho de 400 em diante) e a duração. Entram as chamadas com essa run, as feitas na thread desde a run anterior (a criação da thread, as mensagens adicionadas) e as leituras logo depois dela, até a próxima chamada que não é leitura (a leitura da resposta). Assim aparecem aqui uma run parada em `requires_action` porque o programa nunca enviou o resultado, ou mensagens que entraram em outra run. As consultas da run que um SDK repete enquanto espera viram uma linha só: "×14 · 7 s · last status requires_action". Esse grupo aparece quando o programa faz outra chamada na thread, depois de 10 s sem consulta ou quando o servidor desliga; enquanto a run anda, a seção é lida de novo a cada 3 s.

A seção é uma cascata num eixo de tempo só, com uma barra por chamada na posição e no tamanho dela, para ver onde uma run lenta perdeu tempo. O que a run fez no servidor entra na mesma sequência, pela hora de início, marcado `LLM` ou `TOOL` na coluna do método:
- cada chamada ao modelo, com a barra dividida no tempo até o primeiro token (mais clara) e no resto da resposta;
- cada tool executada no servidor, com a duração;
- uma tool executada pelo programa (`client`), tracejada do momento em que o modelo a pediu até o programa enviar o resultado, ou marcada "waiting for the program" enquanto ele não envia.

Passe o mouse numa barra para ver os números (modelo, tokens, primeiro token, resposta). `GET /api-runs/{run_id}/timeline` devolve os mesmos dados. Uma run que perdeu os eventos da auditoria mostra só as chamadas, com "No server events kept".

Só as chamadas às rotas de conversa são gravadas (`/v1/threads` e o que vem abaixo, `/threads` e o que vem abaixo, `POST /chat`, `POST /tools/result`), como eventos `api_call` da [auditoria](configuration.pt-BR.md#auditoria): nunca o corpo, as mensagens ou os resultados das tools. As chamadas da própria tela ficam de fora: o proxy dela as marca com o cabeçalho `X-Agent-Client: playground`. Um programa que mande esse cabeçalho também fica fora desta seção, sem outro efeito. Runs feitas antes desta versão não mostram chamadas.

