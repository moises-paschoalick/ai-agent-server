# 010 — Health check do LLM (easter egg `/ai/joke`)

**Fase:** 1b (executar antes da 002) · **Depende de:** 001 · **Change OpenSpec sugerida:** `joke-easter-egg`
**Fonte:** `docs/prds/agentcore-master-spec.md` §3 (D-12, D-14), §4 Fase 1b, §11

## Objetivo

Transformar o `/ai/joke` num health check do modelo que também é um easter egg: uma chamada sem parâmetros sorteia uma combinação engraçada de adjetivo e tema, pede a piada ao LLM e mostra qual modelo respondeu e em quanto tempo.

## Escopo

**Dentro:** dicionário de adjetivos e temas, `GET /ai/joke`, campos opcionais no `POST`, resposta JSON com metadados, falha do LLM visível como erro HTTP, remoção do endpoint do README.

**Fora:** proteção com API key (RF-H04, entra na feature 006), escolha de provedor por parâmetro (possível depois da 002).

## Requisitos

| ID | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-H01 | Health check do modelo | `GET /ai/joke` → 200 `{"adjective","content","joke","model","latency_ms"}` com os dois termos sorteados |
| RF-H02 | Dicionário | Arquivo de recursos com ≥ 20 adjetivos e ≥ 20 temas, fictícios e genéricos; `POST /ai/joke` sorteia `adjective`/`content` ausentes ou vazios e usa os informados; termo com mais de 100 caracteres → 400 |
| RF-H03 | Falha visível | Rate limit → 429, timeout → 504, demais erros do LLM → 502, no formato síncrono e sem vazar a chave |

## Detalhes

**Resposta:**

```json
{"adjective":"dramática","content":"um pombo que acha que é gerente","joke":"...","model":"gpt-5.4-mini","latency_ms":812}
```

- `model` vem do nome devolvido pelo provedor.
- `latency_ms` mede só a chamada ao LLM.
- O prompt continua pedindo a piada em português.

**Dicionário:** JSON em `src/main/resources/`, com adjetivos (ex.: dramática, filosófica, de tiozão do pavê, corporativa) e temas do cotidiano e de tecnologia (ex.: café passado às 3 da manhã, deploy na sexta-feira, impressora que só funciona com reza). Nada de nomes reais de pessoas, clientes ou empresas.

**Easter egg (D-14):** sai da tabela de endpoints do README; fica documentado só no master spec e aqui.

## Arquivos afetados

- [`controller/PromptController.java`](../../backend/src/main/java/com/agentcore/controller/PromptController.java)
- novo dicionário em `src/main/resources/`
- [`README.md`](../../README.md) (remover a linha e a menção no status)

## Testes

- `GET /ai/joke` com `ChatModel` falso: 200, termos pertencem ao dicionário, `joke`, `model` e `latency_ms` preenchidos.
- `POST` com os dois campos: usa os valores informados no prompt enviado ao modelo.
- `POST` com campo vazio: sorteia só o que faltou.
- Termo com mais de 100 caracteres → 400.
- `RateLimitException` → 429, `TimeoutException` → 504, outra exceção → 502.
- Dicionário: ≥ 20 entradas em cada lista, sem duplicatas.
