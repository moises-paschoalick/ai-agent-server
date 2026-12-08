# Spec Delta

## ADDED Requirements

### Requirement: Imagens a partir de um checkout no Windows
Os scripts de shell e os templates de configuração do repositório SHALL ter finais de linha LF em um checkout novo, qualquer que seja o sistema ou a configuração do Git. A imagem do front e a imagem única SHALL iniciar mesmo quando os scripts e templates de inicialização copiados para elas estão com CRLF no disco ou sem permissão de execução.

#### Scenario: Checkout novo com conversão para CRLF
- **WHEN** o repositório é clonado com `core.autocrlf=true`
- **THEN** os arquivos `.sh` e `.template` ficam com LF no disco

#### Scenario: Imagem do front com arquivos em CRLF
- **WHEN** a imagem do front é construída com o script e o template de inicialização em CRLF e o container inicia
- **THEN** o container fica saudável, a página abre e `/api` chega ao backend

#### Scenario: Senha do front com arquivos em CRLF
- **WHEN** essa mesma imagem inicia com `FRONTEND_USER` e `FRONTEND_PASSWORD`
- **THEN** o acesso sem credenciais recebe 401, e o acesso com elas abre a página

#### Scenario: Imagem única com arquivos em CRLF
- **WHEN** a imagem única é construída com o script e o template de inicialização em CRLF e o container inicia
- **THEN** `GET /health` responde 200 e a página do playground abre
