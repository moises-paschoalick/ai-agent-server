# Proposal

## Why

O `/ai/joke` é hoje o único endpoint que chama o LLM, e por isso é o jeito mais rápido de saber se o modelo está respondendo. Mas ele exige montar um body, devolve só texto (sem dizer qual modelo respondeu nem quanto demorou) e, quando o LLM falha, cai num 500 genérico. Antes da troca para multi-provedor (feature 002), vale transformá-lo num health check de verdade, que também seja um easter egg divertido. Ver `docs/features/010-joke-easter-egg.md` e as decisões D-12 e D-14 do master spec.

## What Changes

- Novo `GET /ai/joke`, sem body: sorteia um adjetivo e um tema de um dicionário e pede a piada ao LLM.
- `POST /ai/joke` passa a aceitar `adjective` e `content` opcionais; campo ausente ou vazio é sorteado. Termo com mais de 100 caracteres → 400.
- **BREAKING**: a resposta deixa de ser texto puro e passa a ser JSON `{"adjective","content","joke","model","latency_ms"}`.
- Erros do LLM ficam visíveis: rate limit → 429, timeout → 504, demais → 502, no formato de erro síncrono.
- Dicionário de adjetivos e temas fictícios e genéricos nos recursos da aplicação.
- O endpoint sai do README (easter egg, D-14) e fica documentado só no master spec.

Fora desta change: proteção de `/ai/**` com API key (RF-H04, feature 006) e escolha de provedor por parâmetro (depois da 002).

## Capabilities

### New Capabilities

- `llm-health-check`: endpoint `/ai/joke` que verifica se o modelo responde, com sorteio de termos de um dicionário, resposta com modelo e latência, e falha do LLM exposta como erro HTTP.

### Modified Capabilities

Nenhuma. O formato e os códigos de erro já estão em `error-handling` (429, 502, 504); esta change só passa a usá-los.

## Impact

- Código: `controller/PromptController.java`; novo dicionário em `src/main/resources/`; testes novos.
- API: `/ai/joke` muda o formato da resposta (texto → JSON) e ganha `GET`. Não há consumidor além de uso manual (Postman, curl).
- Documentação: `README.md` perde a linha do `/ai/joke` e a menção no status.
- Dependências: nenhuma nova.
