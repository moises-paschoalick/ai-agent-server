# 31. Nó MCP no editor de fluxos

- **Mudança:** a definir (sugestão: `mcp-flow-node`)
- **Origem:** conversa de 23/12/2026 sobre criar fluxos que chamam servidores MCP
- **Depende de:** [`mcp-client`](29-mcp-client.md), de onde vêm a conexão e o cliente. Convém fazer antes o [item 21](21-flow-editor-without-channel.md), para abrir o editor sem criar um canal

## História

Como quem monta uma tool no editor, quero um nó que chama uma tool de um servidor MCP, para juntar serviços numa ordem fixa, sem depender de o modelo acertar cada passo.

## Quando usar cada um

| | MCP no assistant ([item 29](29-mcp-client.md)) | Nó MCP no fluxo |
| --- | --- | --- |
| Quem decide a chamada | o modelo | você, no desenho do fluxo |
| Quem escolhe os argumentos | o modelo | o fluxo, com valores fixos, `msg` ou `contact` |
| Bom para | perguntas abertas | tarefas que precisam sair sempre iguais e dados de cliente |
| Exemplo | "pesquise sobre X" | pesquisar, montar o texto e salvar no Notion |

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose mcp-flow-node`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. O nó

- [ ] Nó **MCP tool** na paleta, ao lado de **HTTP request**, **Postgres**, **Switch** e **Set**
- [ ] Escolher a conexão e depois a tool, na lista que o servidor publica, com a descrição de cada uma
- [ ] No canvas, o nó mostra a conexão e a tool
- [ ] Porta de erro, como nos nós HTTP e Postgres

### 2. Argumentos

- [ ] O formulário sai do schema da tool: texto, número, sim ou não e lista de opções viram campos; os obrigatórios ficam marcados
- [ ] Objetos e listas entram num campo JSON, conferido contra o schema
- [ ] Todo campo aceita expressão, com o mesmo aviso de campo de `msg` que nada preenche
- [ ] Um argumento obrigatório vazio impede publicar

### 3. Resultado

- [ ] `msg.payload` recebe o resultado estruturado da tool, quando ela o envia; senão, o texto, lido como JSON quando for JSON
- [ ] Imagens e arquivos no resultado não entram em `msg`; o nó avisa que foram ignorados
- [ ] Erro informado pela tool, tempo esgotado e servidor fora do ar saem pela porta de erro, com a mensagem

### 4. Testar com segurança

- [ ] O **Test** do fluxo executa as tools de verdade. Se o caminho tem uma tool que não se declara só de leitura, pedir confirmação antes, com o nome dela
- [ ] Nada é repetido sozinho depois de uma falha
- [ ] Na execução, a entrada e a saída do nó com os segredos mascarados, como nos outros nós

### 5. Exportar e importar

- [ ] O `.flow.json` leva o nome da conexão, a URL e o tipo de autenticação, sem o segredo
- [ ] Na importação, o passo de conexões também cria ou escolhe a conexão MCP
- [ ] Se a tool não existe no servidor escolhido, o nó mostra o problema antes de publicar

## Exemplos

- **Pesquisa salva:** `Tool (input)` → Exa, `web_search_exa` → `Set` (título e texto) → Notion, criar página → `Tool (output)` com o link.
- **Chamado de atendimento:** `Tool (input)` com a descrição do problema → CRM, criar chamado, com o cliente em `{{contact.customer_id}}` ([item 30](30-contact-identity.md)) → `Tool (output)` com o número.
- **Diagnóstico:** `Tool (input)` com o serviço e o período → Grafana, consulta de logs → `Switch` (há erros?) → Kubernetes, estado dos pods → `Tool (output)`.

## Já existe

- `FlowNodeType`: validação da configuração, número de saídas, porta de erro e execução com prazo e cancelamento.
- O registro dos nós (`FlowNodeRegistry`) e o painel de cada um (`NodePanel.tsx`).
- `ConnectionField.tsx`, para escolher, criar e testar uma conexão.
- O passo de conexões na importação ([item 14](14-flow-tool-sync.md)).

## Cuidados

- Os limites do fluxo continuam valendo: tempo total, número de passos e tamanho de `msg`. Uma tool MCP lenta pode passar dos 30 segundos padrão do fluxo.
- A permissão é a da conexão. O nó pode chamar qualquer tool dela, então a credencial deve ter o menor acesso possível.
- O texto que volta de um MCP é conteúdo de terceiros. Devolver ao modelo só os campos necessários.

## Fora do escopo

- Laços, para chamar uma tool uma vez por item de uma lista.
- Gerar o fluxo inteiro com IA ([item 17](17-editor-assistants.md)).

## Decisões em aberto

- [ ] A versão publicada guarda o schema da tool do momento da publicação? Sugestão: guardar, e avisar no editor quando o do servidor mudar
- [ ] A conexão deve ter a própria lista de tools permitidas, válida também para os fluxos? Sugestão: sim, se o item 29 mostrar que a lista por assistant não basta

## Como conferir

- [ ] Um fluxo com o nó do Exa, publicado, responde no playground, e o log da run mostra o nó
- [ ] Trocar a tool no painel troca os campos do formulário
- [ ] Um argumento em lista, digitado como JSON inválido, é apontado antes de publicar
- [ ] O **Test** de um fluxo que cria uma página pede confirmação, e cancelar não cria nada
- [ ] Com o servidor MCP desligado, o fluxo segue pela porta de erro
- [ ] Exportar, apagar a conexão e importar: o formulário aparece preenchido e pede só o segredo
