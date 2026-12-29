# Proposal

## Why

Hoje não dá para saber se uma troca de modelo, de instructions ou de documentos melhorou ou piorou um assistant: as respostas erradas chegam seguras e com fonte. No primeiro teste real das bases de conhecimento, um conjunto de perguntas feito à mão mostrou que a busca falhava em uma pergunta e o modelo se confundia em outra, e que trocar o modelo resolvia as duas. Isso precisa ser uma função do servidor, e não um script.

## What Changes

- **Conjuntos de perguntas:** cada pergunta tem a resposta esperada e, se quiser, a passagem que a busca deveria trazer. Também pode ser uma pergunta sem resposta, em que o certo é dizer que não encontrou.
- **Avaliação:** roda um conjunto contra um assistant, com uma ou mais configurações (modelo, instructions e número de trechos) e repetições, sempre em conversas novas.
- **Duas notas separadas:** a da busca (a passagem veio? em que posição?) e a da resposta (certa, parcial ou errada, com o motivo), dada por um modelo avaliador e corrigível por uma pessoa.
- **Comparação:** acertos, custo e tempo de cada configuração, e quais perguntas melhoraram ou pioraram entre duas avaliações.
- **Tela Evals** no painel e rotas `/evals`.
- **Proteção contra efeitos reais:** um assistant com fluxos só é avaliado com autorização explícita, porque um fluxo pode gravar em outro sistema.

**Fora do escopo:**
- conversas de várias mensagens, imagens e áudios como pergunta;
- execução agendada ou automática a cada mudança do assistant;
- respostas simuladas para as tools do cliente;
- gerar perguntas a partir dos documentos;
- compatibilidade com a API de Evals da OpenAI;
- mudar a busca das bases (busca híbrida, contexto nos trechos, reordenação): são changes próprias, medidas com esta.

## Capabilities

### New Capabilities

- `evals`: conjuntos de perguntas, avaliações de um assistant, notas da busca e da resposta, comparação e API.

### Modified Capabilities

- `web-frontend`: tela Evals.

## Impact

- **Backend:** pacote novo `evals`; origem `eval` nas runs, para não aparecerem em Channels; número de trechos por run; auditoria das chamadas do avaliador.
- **Banco:** migração `V9` na migração principal. Não depende de pgvector.
- **Configuração:** `AGENT_EVAL_JUDGE_MODEL` (opcional).
- **Custo:** cada caso faz ao menos uma chamada ao modelo do assistant e uma ao avaliador, com as chaves do dono do servidor.
- **Frontend:** tela nova e item de menu.
- **Documentação:** guia novo (EN e PT), configuração, feature e coleção da API.
