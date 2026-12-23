# Spec Delta

## ADDED Requirements

### Requirement: Versão no menu
O menu do playground SHALL mostrar, no rodapé, a versão do frontend e a data e hora do build dele, no fuso de quem abre a tela (por exemplo `Agent Server v0.1.0 · built 2026-12-22 15:40`, no mesmo formato em qualquer idioma do navegador). A informação SHALL estar no menu com o login ligado e desligado.

#### Scenario: Versão e data do build
- **GIVEN** frontend e backend na versão `0.1.0`, o frontend construído em 2026-12-22 às 18:40 UTC
- **WHEN** um usuário no fuso de São Paulo abre o menu
- **THEN** o rodapé mostra a versão `v0.1.0` e `built 2026-12-22 15:40`, sem aviso

### Requirement: Aviso de frontend e backend diferentes
Quando a versão que o backend informa difere da do frontend, o menu SHALL mostrar também a do backend, com a data do build dele, em destaque, dizendo que um dos dois não foi reconstruído. A data do build sozinha não conta como diferença. Se o backend não responder a versão, o menu SHALL mostrar só a do frontend, sem aviso.

#### Scenario: Backend antigo
- **GIVEN** o frontend na versão `0.2.0` e o backend respondendo `0.1.0`
- **WHEN** o usuário abre o menu
- **THEN** o menu mostra a versão do frontend e, em destaque, `backend v0.1.0` com a data do build dele, e o aviso de que frontend e backend estão em versões diferentes

#### Scenario: Mesma versão, builds em horas diferentes
- **GIVEN** os dois na versão `0.1.0`, construídos com alguns segundos de diferença
- **WHEN** o usuário abre o menu
- **THEN** o rodapé mostra só a versão e a data do frontend, sem aviso

#### Scenario: Backend sem resposta
- **WHEN** o usuário abre o menu e `GET /version` falha
- **THEN** o rodapé mostra a versão e a data do frontend, sem aviso e sem erro
