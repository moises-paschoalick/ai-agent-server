# version-info Specification

## Purpose

Dizer qual versão do Agent Server está rodando, e quando ela foi construída, para quem opera ou testa uma instalação, e não deixar o compose subir uma imagem antiga depois de uma atualização do código.

## Requirements

### Requirement: Rota da versão
O sistema SHALL responder a `GET /version` com 200 e um objeto com `version`, a versão do backend definida no build, e `built_at`, a data e hora do build em ISO 8601 UTC, ou `null` quando o build não a registrou. A rota exige a chave da API, como as demais rotas protegidas.

#### Scenario: Versão e data do build
- **GIVEN** um backend construído na versão `0.1.0` em 2026-12-22 às 18:40 UTC
- **WHEN** o cliente envia `GET /version` com uma chave válida
- **THEN** a resposta é 200 com `version` `0.1.0` e `built_at` `2026-12-22T18:40:00Z` (com os segundos do build)

#### Scenario: Sem a chave
- **WHEN** o cliente envia `GET /version` sem `Authorization`
- **THEN** a resposta é 401 e não traz a versão

### Requirement: Health sem a versão
`GET /health` SHALL continuar respondendo só `{"status":"UP"}`, sem a versão nem a data do build, para que um visitante sem chave não descubra a versão instalada.

#### Scenario: Health aberto
- **WHEN** o cliente envia `GET /health` sem `Authorization`
- **THEN** a resposta é 200 com exatamente `{"status":"UP"}`

### Requirement: Compose reconstrói a cada subida
No `docker-compose.yml`, os serviços construídos a partir do repositório (backend e frontend) SHALL ser reconstruídos a cada `docker compose up`, mesmo sem `--build`, para que uma atualização do código nunca suba uma imagem antiga.

#### Scenario: Subida depois de atualizar o código
- **GIVEN** as imagens já construídas de uma versão anterior do código
- **WHEN** o usuário atualiza o código e roda `docker compose up -d`, sem `--build`
- **THEN** as imagens do backend e do frontend são reconstruídas, e `GET /version` responde a versão e a data do novo build

#### Scenario: Subida sem mudança no código
- **WHEN** o usuário roda `docker compose up -d` duas vezes sem mudar o código
- **THEN** a segunda subida reaproveita o cache do build, e `GET /version` responde a mesma data de build da primeira

### Requirement: Versões iguais no release
A versão do frontend e a do backend SHALL ser a mesma no repositório, e os testes SHALL falhar quando diferirem.

#### Scenario: Versão alterada só de um lado
- **WHEN** a versão do backend vai para `0.2.0` e a do frontend continua `0.1.0`
- **THEN** a suíte de testes do frontend falha dizendo as duas versões
