# 08. Revisão e ajustes da versão 1

Dois levantamentos de dezembro de 2026:

1. [**Ajustes da versão 1**](#1-ajustes-da-versão-1): a lista original, já dividida nas mudanças 01 a 07, e a 09, que saiu da conferência da 04.
2. [**Revisão do repositório público**](#2-revisão-do-repositório-público): avaliação do `ai-agent-server` em 8/12/2026, feita como alguém que conhece o projeto pela primeira vez. Serve de base para as próximas specs.

As [prioridades de segurança](#3-prioridades-de-segurança) juntam a revisão com o [`docs/security.md`](../security.pt-BR.md).

---

## 1. Ajustes da versão 1

| Ajuste | Mudança | Situação |
| --- | --- | --- |
| Arrumar o build no Windows | [01](01-windows-and-proxy-fixes.md) | feito |
| Arrumar o erro 502 | [01](01-windows-and-proxy-fixes.md) | feito |
| Em inglês "Sem assistant (global)", com caixa maior para o nome completo | [02](02-playground-polish.md) | feito |
| Em "Choose a model", mostrar o provider quando só há OpenAI | [02](02-playground-polish.md) | feito |
| Temperature e top P com dropdown e explicação | [02](02-playground-polish.md) | feito |
| Tirar o "Close without saving? What you typed will be lost." ao cancelar a criação do assistant | [02](02-playground-polish.md) | feito |
| Arrumar a frase "preparada no playground com um PDF" na documentação | [02](02-playground-polish.md) | feito |
| Em "Reads scanned PDF pages", ler imagens também | [03](03-chat-image-reading.md) | proposta |
| Gerar a chave do `openssl rand -hex 24` sozinho, para rodar local com menos passos | [04](04-zero-config-secrets.md) | feito |
| Telegram sem precisar de `AGENT_SECRETS_KEY` | [04](04-zero-config-secrets.md) | feito |
| Menos variáveis de ambiente | [04](04-zero-config-secrets.md) e [09](09-clearer-env.md) | feito na 04; `.env.example` enxuto na 09 (proposta) |
| Uma variável só no lugar de `AGENT_API_KEYS` e `AGENT_API_KEY`, que repetem o valor | [04](04-zero-config-secrets.md) e [09](09-clearer-env.md) | a repetição saiu na 04; o nome parecido vira `AGENT_PLAYGROUND_KEY` na 09 (proposta) |
| Definir a chave da OpenAI pelo front | [05](05-provider-keys-in-ui.md) | proposta |
| Trocar as portas do front e do backend, sem deixar as padrão | [06](06-default-ports.md) | proposta |
| Onboarding com IA, que gera o assistant | [07](07-assistant-onboarding.md) | implementado na branch `feat/assistant-onboarding`; falta conferir no navegador |
| Trocar o "Sem assistant (global)", que confunde, por um assistant de exemplo no onboarding | [07](07-assistant-onboarding.md) | fica para a mudança seguinte à 07 |

A correção do Windows está no commit `0f7aa1d`: `.gitattributes` com LF para `.sh` e `.template`, remoção de CRLF nos Dockerfiles e o nginx resolvendo o backend a cada requisição.

---

## 2. Revisão do repositório público

Tudo foi conferido no código público atual. O repositório privado de origem não foi analisado.

### P0: antes de expor o servidor (WhatsApp, webhook público, mais de um cliente)

#### 2.1 Separar chaves de cliente e de admin
- **Problema:** a mesma chave de `AGENT_API_KEYS` que um cliente usa para conversar também lê `/audit/events`, apaga assistants, troca o `/system-prompt` e o `/model` e mexe em `/channels` e `/tools`. Qualquer cliente vira administrador.
- **Onde:** `security/SecurityConfig.java`, `security/ApiKeys.java`, `security/ApiKeyAuthFilter.java`.
- **Direção:** nova variável `AGENT_ADMIN_KEYS`. Rotas de cliente (`/v1/**`, `/chat`, `/threads/**`, `/tools/result`, `/media/**`) aceitam as duas; rotas de administração (`/channels/**`, `/tools/**` exceto `/tools/result`, `/audit/**`, `/system-prompt`, `/model`, escrita em `/v1/assistants`) exigem a de admin. O proxy do playground passa a usar a chave de admin.
- **Aceite:** com uma chave de cliente, `GET /audit/events` e `PUT /system-prompt` respondem 403; `/v1/threads/{id}/runs` funciona.

#### 2.2 Rate limit e teto de custo
- **Problema:** não existe limite de requisições nem de tokens. O servidor só trata o 429 que vem do provedor. Num canal aberto, qualquer pessoa pode gerar milhares de chamadas pagas ao modelo.
- **Onde:** `channels/ChannelProcessor.java` (entrada das mensagens), `controller/ChatController.java`, `api/v1/RunsController.java`.
- **Direção:** limite por contato nos canais e por chave na API (Bucket4j). Teto diário de tokens por canal e por assistant, usando a contagem que a auditoria já grava (`AuditEvent.totalTokens`). Ao estourar, o canal responde um texto configurável e não chama o modelo.
- **Aceite:** a mensagem N+1 de um contato dentro da janela não gera chamada ao modelo nem evento `llm_call`.

#### 2.3 Canais fechados por padrão
- **Problema:** sem `requiredGroupId`, o bot do Telegram responde qualquer pessoa. O README avisa, mas o padrão é aberto.
- **Onde:** `channels/Channel.java`, `channels/GroupAccess.java`, `ChannelEditor.tsx`.
- **Direção:** padrão fechado, com lista de contatos permitidos ou grupo obrigatório. Aberto só com uma escolha explícita na tela.

#### 2.4 Endurecer a senha do playground
- **Problemas:**
  - sem `FRONTEND_USER`/`FRONTEND_PASSWORD`, o playground sobe aberto e só registra um WARNING;
  - não há proteção contra força bruta no nginx;
  - o `htpasswd` é gravado como `{PLAIN}`;
  - a senha dá o mesmo acesso que a `AGENT_API_KEY`, porque o proxy acrescenta a chave: na prática, ela é a chave mestra.
- **Onde:** `docker/single/entrypoint.sh`, `docker/single/nginx.conf.template`, `frontend/docker/15-basic-auth.sh`, `frontend/nginx.conf.template`.
- **Direção:** ~~recusar subir sem senha, a não ser com `PLAYGROUND_OPEN=true`~~ (trocado em 2026-12-09 por senha gerada no log e alerta no playground, veja a [seção 3](#1-proteger-o-playground)); `limit_req_zone` por IP no `location /` (por exemplo, 10 por minuto); gerar o `htpasswd` com bcrypt; documentar que o Basic Auth só é seguro com HTTPS.

### P1: custo e qualidade em produção

#### 2.5 Janela e compactação do histórico
- **Problema:** o `MessageMapper` manda a conversa inteira ao modelo a cada rodada. Nos canais, cada contato tem uma thread eterna: o custo por mensagem cresce sem limite e, um dia, a conversa estoura o contexto. PDFs e transcrições de áudio ficam no histórico para sempre.
- **Onde:** `engine/MessageMapper.java`, `engine/AgentRunner.java`, `memory/ConversationHistory.java`.
- **Direção:**
  1. Janela das últimas N mensagens, configurável, sem separar uma chamada de tool do seu resultado.
  2. Resumo incremental: quando o histórico passa de um limite de tokens, as mensagens que saem da janela são resumidas por um modelo barato, e o resumo fica no início. A cada compactação, o resumo anterior é atualizado com as mensagens que acabaram de sair.
  3. PDFs e transcrições antigas viram uma referência curta com o id do `MediaStore` (por exemplo, "PDF contrato.pdf, 12 páginas, sobre renovação de plano"); uma tool `ler_documento` recupera o conteúdo quando for preciso.
- **Aceite:** em uma thread com 200 mensagens, os `prompt_tokens` por chamada ficam estáveis na auditoria. Mostrar antes e depois é material para post.

#### 2.6 Não devolver a mensagem de exceção ao modelo
- **Problema:** `AgentRunner.executeSystemTool` devolve `"Error: " + e.getMessage()` ao modelo, que pode repassar detalhes internos ao usuário.
- **Direção:** mensagem genérica para o modelo; o detalhe vai para o log.

#### 2.7 Publicar os testes
- **Problema:** o repositório público não tem nenhum teste. A CI pública só compila backend, frontend e imagem, mas o badge aparece como "passando". O `vitest` está nas dependências do frontend sem um script `test`, o que mostra que algo foi removido. Quem chega conclui que o projeto não é testado.
- **Direção:** levar os testes, os docs e as specs para o público. No privado fica só o que é rascunho, interno ou segredo. Revisar fixtures e mocks antes, procurando tokens e URLs internas. Acrescentar `./gradlew test` e `npm test` na CI pública.

### P2: clareza da API e do código

| Item | Problema | Direção |
| --- | --- | --- |
| 2.8 `/ai/joke` | É um health check de LLM com nome de piada | Renomear para `/health/llm`, com prompt mínimo, protegido pela chave de admin e com resultado em cache por alguns minutos |
| 2.9 `/system-prompt` e `/model` globais | Um `PUT` muda a API síncrona para todo mundo e concorre com os assistants | Fazer a API síncrona usar um assistant padrão, ou documentar qual dos dois vale |
| 2.10 Nomes sobrepostos | `/threads` e `/v1/threads` com significados diferentes; `conversation_id` na API síncrona; `/models`, `/model` e `/v1/models` | Padronizar os nomes, ou explicar no guia da API síncrona |
| 2.11 Verbos | `/tools` atualiza com `PUT`, `/channels` com `POST /{id}` | Escolher um padrão nas rotas próprias (no `/v1`, manter o da OpenAI) |
| 2.12 `parallel_tool_calls` | É aceito e ignorado (o worker passa sempre `false`), e não está na lista de diferenças | Acrescentar à lista em `docs/guide/assistants-api*.md` |
| 2.13 Construtores "para testes" | Estão no código de produção do `AgentRunner` | Mover para um builder ou factory nos testes |
| 2.14 `App.tsx` com 654 linhas | Concentra estado, `localStorage` e a lógica de thread | Extrair hooks como `useThread` e `useSettings` |

### P3: evolução

- **Escala horizontal:** hoje os locks são `ReentrantLock` em memória (`runs/ThreadLocks.java`), e por isso só roda uma instância. Caminho: `JdbcLockRegistry` do Spring Integration, ou advisory lock do Postgres, com as runs da fila buscadas no banco por qualquer réplica.
- **Streaming no `/v1`:** a Assistants API original tinha streaming por SSE (`stream: true`, eventos como `thread.run.created` e `thread.message.delta`). É uma adição, não quebra compatibilidade, e permite cancelar no meio de uma chamada, economizando tokens.
- **Interface de canal:** o `Channel` hoje é Telegram (`botId`, `botUsername`), e o `ChannelProcessor` cita o Telegram 24 vezes. Extrair uma interface antes de entrar o WhatsApp.
- **Tela de Usage:** o playground não chama `/audit/events`. Os dados já existem para mostrar tokens e custo por assistant e por dia, latência média por modelo, tools mais chamadas e taxa de erro.
- **Métricas de operação:** não há Actuator, Micrometer nem OpenTelemetry.

### O que já está bom (para o ARCHITECTURE.md e para entrevistas)

**Runs**
- O lock da thread nunca cobre a chamada ao modelo; só protege as transições de estado.
- Toda transição relê o estado dentro do lock, então agendar a mesma run duas vezes é inofensivo.
- O `RunRecovery` fecha, na subida, as runs interrompidas por um reinício (só com `AGENT_STORE=postgres`). Elas viram `failed`, e não são reexecutadas, para não repetir efeitos de tools.
- Os outcomes são selados e tratados com `switch` exaustivo.
- Há três tipos de tool (system, internal e client), e uma tool desconhecida vira resultado de erro em vez de derrubar a run.
- O `submit_tool_outputs` exige exatamente o conjunto de ids esperado.
- O cancelamento é cooperativo, e as runs rodam em virtual threads.

**Segurança**
- As chaves são comparadas em tempo constante, contra todas as chaves configuradas.
- Fecha por padrão: sem `AGENT_API_KEYS`, toda rota protegida responde 401. Aceita várias chaves, o que permite trocar uma sem derrubar os clientes.
- O token do Telegram é criptografado com AES-256-GCM, nonce aleatório e o id do canal como AAD.
- O playground nunca vê a chave: o nginx injeta o `Authorization` (isso explica as variáveis `AGENT_API_KEYS` e `AGENT_API_KEY`).
- PDFs são tratados como hostis: 100 páginas, 10 escaneadas, threads próprias e limite de 30 segundos.
- O download de imagem só aceita HTTPS, com a URL vinda do provedor. Não há `eval` nem execução de processo.
- O `/chat` valida imagens e arquivos antes de gravar.
- A CI tem um canário que impede a chave de entrar no bundle do frontend.

**Infraestrutura e código**
- O nginx resolve o DNS em tempo de execução, desliga o buffering para o streaming, calcula o limite de upload e deixa o healthcheck fora do Basic Auth, com comentário explicando cada linha.
- Os pacotes do backend seguem as funcionalidades (cerca de 200 classes e 13,5 mil linhas, maior arquivo com 510). O frontend é enxuto (cerca de 5,5 mil linhas e poucas dependências).
- Os exemplos têm regras escritas de limpeza de tokens e `pinData`.

### README e apresentação

- Explicar em uma linha por que existem `AGENT_API_KEYS` e `AGENT_API_KEY`: hoje parece erro de digitação. A 04 tirou a repetição, e a [09](09-clearer-env.md) renomeia a do playground para `AGENT_PLAYGROUND_KEY`.
- Uma frase sobre o público logo depois do subtítulo. Sugestão: "seu código da Assistants API rodando com Claude, Gemini ou qualquer modelo do OpenRouter".
- Explicar "thread" antes de usar o termo na seção do Telegram.
- Trocar o GIF com o Telegram simulado por uma gravação com o Telegram de verdade.
- Acrescentar o link "Arquitetura" na barra de navegação, apontando para `ARCHITECTURE.md`.
- Botão "Deploy on Railway" com o template; botão "Run in Postman" com a collection pública.
- Portal da API: gerar o OpenAPI com o springdoc e publicar com Scalar ou Redoc no GitHub Pages. No `/v1`, documentar só as diferenças em relação à OpenAI.
- Documentação do canal WhatsApp: desde janeiro de 2026, a Meta proíbe assistentes de IA de uso geral no WhatsApp Business; agentes focados no negócio continuam permitidos.

### Funcionalidades planejadas: notas de design

**WhatsApp (Cloud API)**
- Pré-requisitos: interface de canal (P3) e rate limit (2.2).
- MVP de texto: verificação do webhook, validação da assinatura `X-Hub-Signature-256`, recebimento, run e resposta.
- Versão completa: áudio, imagem, configuração pela tela e tratamento da janela de 24 horas (fora dela, só template aprovado).
- Custo no Brasil desde 1/10/2026: marketing R$ 0,3217, utilidade, autenticação e serviço R$ 0,035 por mensagem, com 1.000 mensagens de serviço grátis por número por mês. Receber é grátis.

**Editor de fluxos (estilo Node-RED)**
- Base existente: `@xyflow/react`, `components/ChannelFlow.tsx` e `services/flow.ts`, hoje só como visualização (Message → Run → Output), com o canvas travado.
- Falta: destravar o canvas; paleta com os nós do MVP (HTTP, script JS, Postgres, switch); um recurso `/flows` para salvar o grafo; o motor de execução em Java; e um quarto tipo de tool no `AgentRunner` que executa o fluxo.
- A lógica de cores por status do `flow.ts` serve para mostrar a execução ao vivo, nó por nó.
- Script JS com GraalJS: `Context` sem acesso ao host (classes Java, arquivos, rede, threads) e com limite de tempo e de instruções.
- Dados do banco no system prompt: preferir uma tool. Placeholder só para dado conhecido antes da conversa, sempre com consulta pré-definida e parametrizada, delimitando o dado contra prompt injection, e com a parte variável no fim do prompt para não perder o cache.

**MCP**
- Integrar com os servidores MCP do seu GitHub. O Agent Server orquestra; os MCPs executam as tools.

### Posicionamento e divulgação

- **Benchmark:** Dify (MCP nos dois sentidos, plugin oficial de WhatsApp, licença com condições), Langflow (Python, MIT, versão hospedada encerrada em abril de 2026), Flowise (comprado pela Workday), n8n (fair-code), Botpress e Typebot (chatbot, sem compatibilidade com a OpenAI), Astra Assistants, OpenOpenAI e Open Assistant API (imitam a Assistants API, sem canais nem fluxos). A OpenAI desligou a Assistants API em 26/8/2026 e anunciou em junho de 2026 o encerramento do Agent Builder.
- **Diferenciais:** único em Java na categoria; o `/v1` junto com canais e fluxos; Apache 2.0 limpo; roda na infraestrutura da empresa, com código auditável.
- **Frase de posicionamento:** "o servidor de agentes para empresas Java: compatível com a API da OpenAI, na sua infraestrutura, com qualquer modelo e WhatsApp nativo".
- **Modelo:** open core. Aberto: `/v1`, canais e qualquer modelo. Premium, de preferência hospedado: editor de fluxos, conectores de banco, MCP e login com papéis de acesso.
- **Exemplos de demo:** migração da Assistants API em cinco minutos (começar por este); status de pedido no WhatsApp via fluxo; suporte que consulta logs de transações pelo Telegram, com dados fictícios e sem citar empresa; leitura de PDF e áudio.
- **Conteúdo:** post curto no LinkedIn (rascunhos em PT e EN prontos); segundo post com a compactação do histórico, mostrando os tokens antes e depois; artigo sobre a máquina de estados das runs.
- **Onde divulgar:** Medium e dev.to com o título "Assistants API alternative"; r/java; r/LocalLLaMA; Show HN; SouJava. Para quem quiser apoiar: GitHub Sponsors.

---

## 3. Prioridades de segurança

Ordem por risco e esforço, juntando a revisão (seção 2) com os riscos de [`docs/security.md`](../security.pt-BR.md#riscos-conhecidos). Nada desta lista está implementado.

| Ordem | O quê | Origem | Por que agora | Esforço |
| --- | --- | --- | --- | --- |
| 1 | **Proteger o playground** | 2.4 e riscos 1, 2 e 3 | a mudança 04 faz o playground funcionar sem configuração, então precisa sair junto dela | pequeno |
| 2 | **Canais fechados por padrão** | 2.3 | hoje um bot recém-criado responde qualquer pessoa, com custo | pequeno |
| 3 | **Limite por contato nos canais** | 2.2 (parte 1) | protege o custo mesmo com o canal aberto por escolha | médio |
| 4 | **Chaves de cliente e de admin** | 2.1 | só pesa quando uma chave é entregue a outra pessoa ou sistema | médio |
| 5 | **Teto diário de tokens e limite por chave na API** | 2.2 (parte 2) | depende do item 3 e da auditoria | médio |
| 6 | **Ajustes menores** | 2.6 e riscos 7, 8 e 9 | baixo risco, pouco trabalho | pequeno |

### 1. Proteger o playground

Uma mudança só, antes ou junto da 04. Detalhes em [`docs/security.md`](../security.pt-BR.md#p1-proteger-o-playground).

- **Local sem senha:** o Compose vem com `PLAYGROUND_OPEN=true`, e `docker compose up -d` basta para rodar. Quem roda localmente está testando o projeto.
- **Alerta amarelo no topo do playground**, como o do Keycloak, sempre que não há uma senha definida pela pessoa, com link para a documentação de como definir uma.
- **Fora do Compose** (imagem única, Railway, `docker run`): sem `FRONTEND_PASSWORD`, o container gera uma senha e a mostra no log, como no projeto do Node-RED (`node-red-docker/node-init/user-provision.js`). Diferenças: a senha não muda a cada reinício, porque o hash fica no volume, e aparece no log só quando é gerada.
- **O servidor não tenta descobrir se a porta está aberta para a rede:** não há como saber de dentro do container. Quem decide é o `PLAYGROUND_OPEN`.
- **Continuam, porque não acrescentam passos:** portas do Compose e do `npm run dev` só em `127.0.0.1`/`localhost`; conferência de `Host` e `Origin` no proxy, que protege contra sites maliciosos mesmo localmente; hash da senha e `limit_req` por IP; CSP e `frame-ancestors`.

**Risco aceito:** no uso local, alguém na mesma rede pode usar o playground se a porta for aberta para a rede sem senha.

**Atenção:** quem já roda a imagem única na Railway sem senha passa a ver um pedido de senha depois da atualização, com a senha no log do deploy. Precisa de aviso nas notas da versão.

**Decidido em 2026-12-09.**

### Pontos a decidir

- **2.1 e o `/v1/assistants`:** quem migra da Assistants API cria assistants pelo SDK. Exigir a chave de admin para escrever nessa rota quebra esse fluxo. Uma opção é deixar `/v1/**` inteiro como rota de cliente e proteger só as rotas próprias.
- **2.3 e os canais existentes:** canais que hoje respondem qualquer pessoa continuam abertos ou passam a fechados? Recomendo manter como estão e mostrar um aviso na tela, para não parar um bot em produção.
- **2.6:** os erros de validação das tools de sistema, como fuso desconhecido ou data inválida, ajudam o modelo a corrigir o pedido. Recomendo manter esses e trocar só os erros inesperados por uma mensagem genérica.
