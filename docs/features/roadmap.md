# Roadmap

Ideias e "seria bom ter", sem data nem compromisso. Há duas lentes de prioridade: a do produto (o item 1, que é o que o usuário procura quando vê o que os channels fazem) e a do mercado de fintechs, na seção abaixo. O que é de curto prazo (propostas prontas, ajustes da versão 1) fica no [check-list](check-list.md).

## Foco: fintech

Para uma fintech, o que pesa é rodar o projeto na própria infraestrutura (self-hosted), com segurança, rastreabilidade e alta disponibilidade. Recurso de dados vem depois. Os passos 1 e 2 tornam o projeto aprovável numa revisão de arquitetura e de segurança; o 3 e o 4 o tornam útil. Com os quatro, dá para fazer um piloto e deixar o piloto decidir o resto.

1. **SSO e auditoria com identidade** (item 7). Login pelo provedor de identidade da empresa (OIDC: Keycloak, Azure AD/Entra ID ou outro). A auditoria que já existe (decisão D-28) registra chamadas ao modelo, tokens, custo, tools e mudanças, sem o texto das mensagens e com a chave só como hash; falta a identidade de quem fez cada coisa, os argumentos das tools mascarados, o texto completo como opção desligada por padrão, a exportação para o SIEM e a prova de que nada foi alterado.
2. **Alta disponibilidade e pacote de operação** (item 8). As 3 mudanças no backend já planejadas, mais PostgreSQL obrigatório em produção, métricas e rastreamento (OpenTelemetry), segredos no Vault ou KMS, Helm chart e política de backup.
3. **Proteção de dados e provedores aprovados** (itens 10 e 11). Mascarar CPF, cartão e e-mail no que o cliente digita e no que vai para o modelo (LGPD); lista de modelos e provedores aprovados pelo administrador; provedores corporativos (Azure OpenAI, Bedrock, modelo na rede do cliente) com credencial sem chave fixa.
4. **Conector Postgres somente leitura com o cliente imposto pelo servidor** (item 2). É onde está o valor de negócio: transações, limites, status de pedidos. O filtro do cliente vem da identidade autenticada, nunca do modelo.
5. **Editor de tools HTTP declarativo, com debug e sem JS** (item 1, perfil fintech). Atrás de uma flag, desligada por padrão; `requires_action` continua o padrão. É o que a demonstração mostra quando alguém vê os channels.
6. **WhatsApp Business** (item 12). No Brasil, o atendimento de fintech acontece no WhatsApp, não no Telegram.
7. **Depois, conforme o piloto:** guardrails e atendimento humano (item 13), multi-tenant só se for vendido como SaaS (item 6), ingestão de dados (itens 4 e 5; a fintech já tem pipeline próprio e vai querer que o agente consulte o que existe) e editor de tabelas (item 3; não faz diferença para esse comprador).

## Prioridade

### 1. Editor de tools nativo, executado no servidor

**Situação (19/12/2026):** a base está pronta nos [fluxos de tools](023-tool-calling-edit-flow.md): HTTP e Postgres executados no servidor, com teste e debug de cada nó. Não foram feitos o JS no servidor e a geração da integração pela IA. O que vem a seguir no editor está nos PRDs [17](../prds/17-editor-assistants.md) e [21](../prds/21-flow-editor-without-channel.md).

**Por quê.** Quem vê o assistant respondendo no Telegram (e depois no WhatsApp) quer que ele *faça* coisas: consultar um pedido, gravar um cadastro, chamar uma API. Hoje toda tool criada no editor é executada por fora: a run para em `requires_action` e alguém (Node-RED, n8n, um script) manda o resultado pela API. A ideia é não precisar subir outro serviço para isso: a IA gera a integração mais rápido do que montar um fluxo à mão.

**Como seria.**

- **Onde roda (`executor`), por tool:**
  - `server`: o servidor executa a tool dentro do loop da run, como já faz com as system tools. A run não passa por `requires_action`.
  - `external`: como hoje; a run para e espera o `submit_tool_outputs` pela API.
- **Ação:** uma requisição HTTP (método, URL com `{{cidade}}`, headers, corpo) ou uma consulta a um banco conectado (item 2), com parâmetros fixos e nunca SQL escrito pelo modelo.
- **Entrada e saída em JS (opcional):** uma função monta a requisição a partir dos argumentos do modelo; outra reduz a resposta ao que volta para o modelo (por exemplo, 3 campos de 200).
- **Segredos:** tokens e senhas cifrados com o `SecretCipher` e usados como `{{secret.api_token}}`. Nunca entram no contexto do modelo nem no debug.
- **Geração pela IA:** descrever a tool, ou colar um `curl` ou um trecho de OpenAPI; o gerador (que já escreve o JSON Schema) preenche URL, headers e JS.
- **Limites:** só hosts permitidos (contra chamadas a endereços internos, SSRF), timeout, tamanho máximo da resposta e auditoria de cada chamada em `audit_events`.

**Debug, no estilo do `msg.payload` do Node-RED.** Cada execução guarda um rastro com o JSON de cada etapa, que o editor mostra em sequência:

```
argumentos do modelo -> depois do JS de entrada -> requisição HTTP -> resposta crua
                     -> depois do JS de saída -> o que o modelo recebeu
```

- Cada etapa com o tempo gasto; num erro, a etapa onde parou e a mensagem.
- Os segredos aparecem mascarados (`SecretMasker`).
- O botão **Test** do editor roda a tool com argumentos de exemplo e mostra esse rastro.
- O mesmo rastro aparece na mensagem do channel e na run, para depurar uma conversa real.
- Retenção curta e limite de tamanho por etapa, porque as respostas podem trazer dados pessoais.

**Interno ou externo, sem conflito.** Se a mesma chamada pudesse ser atendida pelo servidor e por um fluxo de fora, as duas executariam o efeito (por exemplo, criar o mesmo pedido duas vezes). Por isso a decisão é por tool e tomada antes da chamada:

- uma tool `server` nunca aparece em `requires_action`, então o Node-RED ou o n8n não a recebe;
- numa rodada com tools dos dois tipos, o servidor executa as suas e a run para só com as externas pendentes;
- "desligar" as chamadas externas é trocar o `executor` no editor; a migração do Node-RED vai tool por tool;
- um interruptor por assistant, "tools pausadas", corta todas numa emergência;
- para as externas, um webhook `run.requires_action` avisa o n8n ou o Node-RED, sem consulta periódica.

**O JS no servidor (GraalJS).** É o ponto que mais pesa na decisão "nativo ou Node-RED":

- **Sandbox completo** (`SandboxPolicy.ISOLATED`/`UNTRUSTED`, com limite real de memória via `sandbox.MaxHeapMemory`, CPU e pilha): existe no Oracle GraalVM desde a 23.1 e, a partir da **GraalVM 25.1, também no Community**, com os artefatos `js-isolate-community`. Custa uma imagem nativa do isolate por plataforma (artefato maior) e só aceita ECMAScript 2022.
- **Sem os artefatos de isolate** (ou antes da 25.1 no Community): dá para usar `HostAccess.NONE`, sem I/O, com limite de instruções (`ResourceLimits.statementLimit`) e de tempo, mas **sem limite real de memória**. Um script pode esgotar a memória do servidor.
- **Consequência:** com o isolate, o JS no servidor é viável para scripts de usuários. Sem ele, o JS fica restrito a quem administra o servidor, ou roda fora do processo (um worker separado).

**Perfil fintech.** Em ambiente regulado, o caminho aprovável é uma versão menor:

- só o executor HTTP **declarativo**: templates de URL, headers e corpo, e mapeamento de campos da resposta (JSONPath), **sem JS**. A superfície de ataque fica restrita a SSRF, que a lista de hosts bloqueia;
- o debug continua: é exatamente o que um auditor quer ver;
- a execução no servidor fica atrás de uma flag (`tools.server.enabled`), desligada por padrão nesse perfil; `requires_action` continua o padrão, e as chamadas às APIs internas podem seguir feitas pela rede do cliente;
- os segredos vêm do Vault ou do KMS da empresa, em vez de ficarem no banco;
- o JS só entra depois, e só com o isolate da GraalVM 25.1+.

**Prós**

- O usuário monta e testa a integração na mesma tela do assistant, sem subir e manter outro serviço.
- O channel responde sem depender de um fluxo externo estar no ar; menos latência e um ponto de falha a menos.
- O debug fica junto da conversa: a mesma run mostra o que o modelo pediu e o que a API devolveu.
- Segredos, auditoria e custo ficam num lugar só.
- Node-RED e n8n continuam possíveis pela API, sem sobreposição.

**Contras**

- O servidor passa a executar código e requisições definidos por usuários: SSRF, vazamento de dados e scripts abusivos viram responsabilidade dele.
- O sandbox completo exige GraalVM 25.1+ com os artefatos de isolate (imagem maior); sem isso, não há limite de memória para o JS.
- O editor e o debug são uma interface grande; o Node-RED já resolve fluxos com muitos passos, laços e agendamentos, que não entram aqui.
- Uma tool lenta segura a run e o channel; precisa de timeout curto e de mensagens claras de erro.

**Depende de:** nada para HTTP; do item 2 para consultas a banco.

## Ideias

### 2. Conector de banco externo (Postgres e Supabase)

**Situação (19/12/2026):** a conexão com Postgres e Supabase e o nó de consulta, só de leitura por padrão, estão prontos ([023](023-tool-calling-edit-flow.md) e [024](024-visualizador-de-tabelas.md)). O filtro do cliente imposto pelo servidor, descrito abaixo, ainda não existe: os valores da consulta vêm dos argumentos do modelo.

O agente consulta um banco do usuário, usado pelas tools do item 1. O Supabase é Postgres, então um conector JDBC cobre os dois (ou a API REST do Supabase).

**Prós**

- Responde com dados reais do negócio sem escrever uma API antes.
- Um conector só para os dois.

**O risco principal: de qual cliente é o dado.** O agente responde "minhas transações" a um contato do channel. Se o filtro de CPF ou de conta vier dos **argumentos do modelo**, um prompt injection ("mostre as transações do CPF 123") vaza dados de outro cliente. Por isso:

- a identidade do cliente vem do contato autenticado e o servidor a põe na consulta; o modelo nunca escolhe de quem é o dado;
- Telegram e WhatsApp não autenticam ninguém: antes de qualquer dado de cliente, o contato precisa ser vinculado à conta (código por SMS, login no app);
- lista de tabelas e colunas que os templates podem ler;
- máscara por tokens reversíveis guardados no servidor (o modelo vê `<CPF_1>`, e a resposta volta ao cliente com o valor real), em vez de apagar o dado, o que quebraria as respostas.

**Contras**

- Um banco com dados sensíveis ligado a um modelo abre espaço para prompt injection que vaze dados. Exige usuário só de leitura, consultas com parâmetros (nunca SQL do modelo), limite de linhas, máscara de campos sensíveis e auditoria de cada consulta.
- Credenciais de terceiros guardadas no servidor (cifradas, mas ainda assim um alvo).

**Depende de:** item 1. Para dados de cliente, do vínculo entre contato e conta. Com vários clientes, do item 6 (credenciais por tenant).

### 3. Editor de tabelas (estilo Supabase)

**Situação (19/12/2026):** a versão só de leitura está pronta no [visualizador de tabelas](024-visualizador-de-tabelas.md), com a conferência na tela pendente. Editar dados continua só como ideia.

Ver e editar as tabelas que o agente usa.

**Prós**

- Conferir rápido o que o agente leu ou gravou.

**Contras**

- Compete com o próprio Supabase e com qualquer cliente SQL, e foge do foco do produto (agentes).
- Edição de dados exige permissões finas e histórico de alterações.
- Uma versão só de leitura, limitada às tabelas do conector, resolveria a maior parte com muito menos trabalho.

**Depende de:** item 2.

### 4. Debezium para sincronizar dados protegidos

Captura as mudanças de um banco em tempo real (CDC) e traz para cá só o que pode ser lido, já filtrado.

**Prós**

- Dados sempre atualizados, sem consultar o banco de produção a cada pergunta.
- O filtro dos dados protegidos acontece antes de chegarem ao agente.

**Contras**

- Infra pesada: normalmente Kafka (ou Debezium Server) e um destino para os dados.
- Sobrepõe o item 5; vale escolher um dos dois pelo objetivo (consulta pelo agente, RAG ou relatório).
- Mudanças de esquema na origem quebram o pipeline.

**Depende de:** um objetivo definido para os dados; provavelmente do RAG (item 9) ou do item 2.

### 5. Airbyte e ClickHouse para dados filtrados

O Airbyte copia dados em lotes de várias fontes; o ClickHouse guarda para consultas analíticas rápidas.

**Prós**

- Muitos conectores prontos no Airbyte.
- O ClickHouse responde agregações grandes rápido ("quanto vendeu por região").

**Contras**

- Dois sistemas a mais para operar.
- Os dados chegam com atraso (lotes), ao contrário do item 4.
- Sobrepõe o item 4 na ingestão; o ClickHouse só se justifica se o uso for analítico.

**Depende de:** o mesmo objetivo do item 4.

### 6. Multi-tenant

Vários clientes no mesmo servidor, cada um com seus assistants, threads, channels, chaves e custos.

**Prós**

- Um servidor atende vários clientes; o custo por cliente sai da página Costs.

**Contras**

- `tenant_id` em todas as tabelas e em todas as consultas; um esquecimento vaza dados entre clientes.
- Chaves de API, segredos e conectores passam a ser por tenant.

**Depende de:** item 7 (login).

### 7. Login (SSO) e auditoria com identidade

Usuários com login e papéis (administrador, editor de assistants, leitor), no lugar da chave única do playground, pelo provedor de identidade da empresa via OIDC (Keycloak, Azure AD/Entra ID ou outro).

A auditoria de hoje (`audit_events`, decisão D-28) não guarda texto de mensagens nem argumentos de tools, de propósito: a LGPD pede o mínimo de dados. Para compliance, ela cresce sem passar a guardar tudo:

- a identidade de quem fez cada coisa (usuário do SSO ou contato do channel);
- os argumentos das tools gravados **mascarados**;
- o texto completo como opção **desligada** por padrão, com retenção própria;
- exportação para o SIEM do time de segurança;
- prova de integridade: eventos só acrescentados e encadeados por hash.

**Prós**

- Padrão de mercado (OIDC), com SSO e MFA prontos; é o primeiro pedido de qualquer fintech.
- Permite saber quem mudou cada assistant ou tool na auditoria.

**Contras**

- Mais um serviço para operar (o Keycloak e o banco dele).
- O caminho simples de hoje (só a chave do provedor para começar) precisa continuar existindo para quem roda sozinho.

**Depende de:** nada; é a base do item 6.

### 8. Várias instâncias e fila de runs no banco

Hoje o servidor roda numa instância só ([deployment](../deployment.pt-BR.md#escala)). Para várias: a trava por thread no banco, a fila de runs com `SELECT ... FOR UPDATE SKIP LOCKED` e os sinais de cancelamento lidos do banco.

**Prós**

- Escala horizontal e atualização sem parar o serviço.

**Contras**

- Só com PostgreSQL; o modo `memory` continua de uma instância.
- Testes de concorrência mais difíceis; a escala vertical atende bem enquanto o limite for a cota do provedor.

Para uma revisão de arquitetura de banco ou fintech, a alta disponibilidade vem com um pacote de operação: PostgreSQL obrigatório em produção, métricas e rastreamento (OpenTelemetry), probes de prontidão, segredos no Vault ou KMS em vez de arquivo, Helm chart para Kubernetes e política de backup documentada.

**Depende de:** PostgreSQL.

### 9. Outras ideias já citadas no repositório

- **RAG com pgvector:** responder com base em documentos do usuário (citado na master-spec, Q-7, e no deployment). Implementado na change `knowledge-bases`, faltando só o teste real num canal: [feature 030](030-bases-de-conhecimento.md) e [PRD 34](../prds/34-knowledge-bases.md).
- **Busca híbrida nas bases de conhecimento** (próxima change depois da `knowledge-bases`): combinar a busca por palavra exata com a busca por significado, com RRF (Reciprocal Rank Fusion), para achar códigos de produto e nomes próprios. **Prioridade alta:** no recall@5 medido em 2026-12-28, a busca achou 100% das perguntas diretas, 89% das com sinônimos e nenhuma das 9 com código de produto.
- **Streaming no `/v1`:** hoje só o `/chat` faz streaming (master-spec, fora do escopo). Os run steps já existem, pelo [log da run](025-log-da-run.md).
- **Orçamento e alertas de custo:** limite por assistant ou por tenant, com aviso, e o custo do cache de prompt (fora do escopo da `ai-finops`).

### 10. Proteção de dados e modelos aprovados

Mascarar CPF, número de cartão, e-mail e telefone no que o cliente digita no chat e no que vai para o modelo, antes de gravar e antes de enviar; e uma lista, definida pelo administrador, dos provedores e modelos que podem receber dados (por exemplo, só Azure OpenAI no Brasil ou um modelo na rede do cliente), sem retenção de dados no provedor.

**Prós**

- Atende a LGPD, inclusive a transferência internacional de dados, que pesa na escolha do provedor.
- Um modelo novo e barato não entra em produção sem aprovação.

**Contras**

- A detecção de dados pessoais erra para os dois lados: mascara demais (o modelo não entende a pergunta) ou de menos.
- Tokens reversíveis exigem guardar o mapa token → valor com o mesmo cuidado do dado original.

**Depende de:** nada; a lista de modelos aprovados reaproveita o catálogo de `GET /v1/models`.

### 11. Provedores corporativos

O provedor `openai-compatible` já atende Azure OpenAI, os modelos OpenAI-compatíveis do Bedrock e modelos na rede do cliente (ver [provedores compatíveis](../guide/providers.pt-BR.md)). Falta:

- um tipo `bedrock` (com o `BedrockChatModel` do LangChain4j, API Converse), para Claude, Nova e Llama no Bedrock, com credenciais IAM;
- login sem chave fixa: Entra ID (managed identity) no Azure e papel IAM (SigV4) no AWS;
- preço por modelo configurável, para o custo de um deployment do Azure ou de um modelo local não aparecer como "no price".

**Prós**

- A fintech usa a conta de nuvem que já tem, com contrato, região e controle de acesso dela.
- Um modelo na própria rede elimina o envio de dados para fora.

**Contras**

- Mais um tipo de provedor para manter e testar (precisa de contas reais no Azure e no AWS).
- O IQ e o preço da OpenRouter não se aplicam a deployments com nome próprio.

**Depende de:** nada.

### 12. WhatsApp Business

O mesmo caminho do Telegram, pela API oficial do WhatsApp Business; as tools do item 1 valem para os dois.

**Prós**

- É o canal de atendimento das fintechs no Brasil.

**Contras**

- A API oficial tem aprovação da Meta, modelos de mensagem pré-aprovados e cobrança por conversa.
- Janela de 24 horas para responder fora de um modelo aprovado.

**Depende de:** nada; para dados de cliente, do vínculo entre contato e conta (item 2).

### 13. Guardrails e atendimento humano

Manter o agente nos assuntos aprovados, detectar prompt injection, limitar mensagens por contato e passar a conversa para um atendente humano quando o agente não souber ou o cliente pedir.

**Prós**

- Reduz o risco de o agente prometer o que não deve (crédito, estorno) ou ser manipulado.
- A passagem para humano é exigida em atendimento regulado.

**Contras**

- Detecção de prompt injection nunca é completa; não substitui o controle de dados do item 2.
- A passagem para humano precisa de uma fila e de uma tela de atendimento, ou da integração com uma ferramenta que a fintech já usa.

**Depende de:** nada para os limites; da tela de channels para a passagem a humano.
