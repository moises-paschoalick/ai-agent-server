# Spec Delta

## Purpose

Verificações automáticas de segurança do repositório: análise estática do código, vulnerabilidades em dependências e imagens, configuração de containers, segredos commitados e ataque ao app rodando, com política de bloqueio, exceções e fixação das dependências do próprio CI.

## ADDED Requirements

### Requirement: Análise estática do código
Todo push e toda pull request contra `main` SHALL passar por análise estática de segurança do backend (Java) e do frontend (TypeScript), além de uma rodada semanal na `main`. Os alertas SHALL aparecer na aba de segurança do repositório e na pull request que os introduz.

#### Scenario: Pull request com uma falha nova
- **WHEN** uma pull request introduz código com uma falha conhecida (por exemplo, SQL montado com texto do usuário)
- **THEN** a análise gera um alerta com o arquivo e a linha, visível na pull request

#### Scenario: Rodada semanal
- **WHEN** a semana passa sem pushes
- **THEN** a análise roda na `main` mesmo assim, com as regras atualizadas

### Requirement: Vulnerabilidades em dependências e imagens
O CI SHALL verificar CVEs conhecidos nas dependências do frontend, nas bibliotecas Java e nas imagens construídas (pacotes do sistema e o jar dentro delas). As dependências Java SHALL também ser enviadas ao grafo de dependências do repositório, para gerar alertas quando um CVE for publicado depois do merge.

#### Scenario: Biblioteca com CVE grave e correção disponível
- **WHEN** uma pull request traz uma dependência com CVE CRITICAL ou HIGH que já tem versão corrigida
- **THEN** a verificação falha e mostra o pacote, o CVE e a versão que corrige

#### Scenario: CVE sem correção
- **WHEN** a única vulnerabilidade encontrada não tem versão corrigida
- **THEN** ela aparece no relatório, mas a verificação não falha

#### Scenario: CVE publicado depois do merge
- **WHEN** sai um CVE para uma biblioteca Java já usada na `main`
- **THEN** o repositório recebe um alerta de dependência sem precisar de um novo push

### Requirement: Configuração de containers
O CI SHALL verificar os Dockerfiles e os arquivos compose em busca de configurações inseguras e SHALL falhar nas de gravidade HIGH ou CRITICAL.

#### Scenario: Imagem rodando como root
- **WHEN** uma pull request remove o usuário sem privilégios de um Dockerfile
- **THEN** a verificação de configuração falha e aponta o Dockerfile

### Requirement: Segredos no repositório
Todo push SHALL ser verificado em busca de segredos (chaves de API, tokens, chaves privadas), e qualquer segredo encontrado SHALL falhar a verificação. Valores de exemplo e canários de teste documentados não contam como segredo.

#### Scenario: Chave commitada
- **WHEN** um commit inclui uma chave de provedor real
- **THEN** a verificação falha e aponta o arquivo, sem mostrar o valor inteiro no log

#### Scenario: Canário do CI
- **WHEN** a varredura encontra o valor canário usado pelo CI para testar o bundle do front
- **THEN** ele não é tratado como segredo

### Requirement: Teste dinâmico do app rodando
O CI SHALL subir a stack do compose e atacá-la com um scanner dinâmico: o playground pela página e a API pelo contrato OpenAPI do repositório, autenticada com uma chave criada só para o teste. SHALL rodar em pull requests contra `main` e semanalmente. O relatório SHALL ficar disponível como artefato da execução. Enquanto o bloqueio não for ligado, os achados não falham a pull request.

#### Scenario: Header de segurança ausente
- **WHEN** o playground responde sem um header de segurança esperado
- **THEN** o achado aparece no relatório da execução, com a URL

#### Scenario: Endpoints autenticados
- **WHEN** o scanner testa a API
- **THEN** ele chega aos endpoints protegidos com a chave de teste, e não só às respostas 401

### Requirement: Exceções versionadas
Uma vulnerabilidade aceita SHALL ser registrada num arquivo de exceções versionado, com o identificador, o motivo e uma data de validade. Uma exceção vencida SHALL deixar de valer, e a verificação volta a falhar.

#### Scenario: Exceção com validade
- **WHEN** um CVE sem impacto no projeto é adicionado às exceções com motivo e validade
- **THEN** a verificação deixa de falhar por ele até a data de validade

#### Scenario: Exceção vencida
- **WHEN** a data de validade de uma exceção passa
- **THEN** a verificação volta a falhar pelo CVE

### Requirement: Dependências do CI fixadas
Toda action usada nos workflows SHALL ser referenciada pelo SHA completo do commit, com a versão num comentário. Toda imagem base dos Dockerfiles e toda imagem do compose SHALL ser fixada por digest. Cada job SHALL declarar só as permissões de que precisa. As atualizações automáticas de dependências SHALL continuar abrindo pull requests para essas referências.

#### Scenario: Tag de action trocada
- **WHEN** a tag de uma action usada pelo CI passa a apontar para outro commit
- **THEN** o CI continua rodando o commit fixado, e a mudança só entra por uma pull request de atualização

#### Scenario: Job sem permissão de escrita
- **WHEN** um job só lê o código e roda verificações
- **THEN** ele roda com permissão de leitura do conteúdo, sem escrita no repositório

### Requirement: Política de divulgação
O repositório SHALL ter uma política de segurança que explica como reportar uma vulnerabilidade em privado, sem abrir uma issue pública, e o que esperar depois do relato.

#### Scenario: Pesquisador encontra uma falha
- **WHEN** alguém encontra uma vulnerabilidade e abre a aba de segurança do repositório
- **THEN** encontra a política e um canal privado para o relato
