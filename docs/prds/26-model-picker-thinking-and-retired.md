# 26. Seletor de modelos: raciocínio e modelos fora da lista

- **Mudança:** a definir (sugestão: `model-picker-status`)
- **Origem:** teste da `stop-run` em 19/12/2026: não dava para saber quais modelos raciocinam, e a busca por `o4-mini` não explicava por que ele não aparecia
- **Depende de:** [`model-ranking`](10-model-ranking.md), que já lê a lista pública da OpenRouter

## História

Como quem escolhe o modelo de um assistant, quero saber quais modelos raciocinam e quais saíram do ar, para não escolher às cegas nem salvar um modelo que vai falhar.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose model-picker-status`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. Modelos que raciocinam

- [ ] Etiqueta **Thinking** no card do modelo que raciocina por padrão
- [ ] Filtro **Thinking**, que combina com as abas Text, Image, OCR e All
- [ ] Dica na etiqueta: o raciocínio gasta tokens do limite por resposta e deixa a resposta mais lenta

### 2. Modelo fora da lista

- [ ] Ao buscar um modelo que o provedor não lista, um aviso em amarelo diz que ele não está disponível para a chave e pode ter sido descontinuado
- [ ] O aviso também aparece no modelo já salvo em um assistant ou nas configurações, quando ele some da lista
- [ ] Ainda é possível usar o id digitado, porque a lista do provedor pode estar incompleta
- [ ] Sem aviso quando a lista do provedor não pôde ser lida

### 3. Data de saída

- [ ] Modelo com data de desligamento conhecida mostra a data em amarelo

## O que já se sabe

Lista pública da OpenRouter em 19/12/2026:

- **Raciocínio:** o campo `reasoning` diz se ele é obrigatório (`mandatory`) ou ligado por padrão (`default_enabled`). `gpt-5-mini` é obrigatório, `gpt-5.5` vem ligado e `gpt-5.4-mini` vem desligado. Alguns, como o `claude-haiku-5.5`, não informam o padrão.
- **Data de saída:** o campo `expiration_date` traz a data de desligamento de alguns modelos.
- **Modelo que já saiu:** ele some da lista. Não há um dado que separe "descontinuado" de "nunca existiu" ou "sem acesso", e por isso o aviso diz "pode ter sido".

## Decisões em aberto

- [ ] Mostrar também os modelos que podem raciocinar, mas vêm com isso desligado?
- [ ] Permitir ligar o raciocínio e escolher o esforço por assistant? É maior, e se cruza com o [item 18](18-openai-responses-api.md)

## Como conferir

- [ ] Com o filtro **Thinking**, `gpt-5.5` aparece e `gpt-5.4-mini` não
- [ ] Buscar `openai:o4-mini` mostra o aviso em amarelo e ainda deixa usar o id
- [ ] Com a lista da OpenAI fora do ar, nenhum modelo dela recebe o aviso
