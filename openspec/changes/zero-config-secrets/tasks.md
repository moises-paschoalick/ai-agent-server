# Tasks

## 1. Chaves no backend

- [ ] 1.1 Criar a classe que lê e gera um arquivo de chave (temporário com `600`, sem substituir um existente, erro claro para conteúdo inválido). Conferir com testes unitários: criação, reuso, permissão, arquivo vazio e pasta sem escrita
- [ ] 1.2 Ignorar `*.key` de `data/` e `backend/data/` no `.gitignore`. Conferir com `git check-ignore` nos dois arquivos das duas pastas
- [ ] 1.3 Fazer `ApiKeys` aceitar a chave do playground (`AGENT_API_KEY` ou o arquivo de `AGENT_PLAYGROUND_KEY_FILE`), com aviso no log quando não houver nenhuma chave. Isolar os testes do `.env` do desenvolvedor. Conferir com testes: variável, arquivo gerado, reinício com a mesma chave, variável acima do arquivo, `AGENT_API_KEYS` vazia e arquivo que não pode ser gravado
- [ ] 1.4 Fazer `SecretCipher` usar `AGENT_SECRETS_KEY` ou `secrets.key`, gerando o arquivo só ao cifrar o primeiro segredo, com o aviso para PostgreSQL. Conferir com testes: nada gravado ao iniciar, primeiro segredo, reinício, valor copiado para a variável, arquivo truncado e nenhum valor de chave no log

## 2. Canais do Telegram

- [ ] 2.1 Trocar o `requireKey` de `ChannelService` pela garantia da chave antes de chamar o Telegram. Conferir com testes: canal criado sem `AGENT_SECRETS_KEY` e 400 sem chamada ao Telegram quando a chave não pode ser gravada
- [ ] 2.2 Ajustar a mensagem do canal em `error` para a chave perdida. Conferir com testes de reinício, em memória e em PostgreSQL: chave perdida deixa o canal em `error` sem gravar chave nova, e digitar o token de novo o recupera
- [ ] 2.3 Atualizar os guias do Telegram em inglês e português, os READMEs e `docs/collection/generate.py`, gerando de novo os arquivos da coleção. Conferir que nenhuma página diz que os canais exigem `AGENT_SECRETS_KEY`

## 3. Front e Compose

- [ ] 3.1 Na imagem do front, ler a chave do arquivo quando `AGENT_API_KEY` está vazia e avisar no log quando não há nenhuma. Incluir o script no tratamento de CRLF e no `.gitattributes`. Conferir na imagem construída: só arquivo, variável acima do arquivo, sem nenhuma das duas e script em CRLF
- [ ] 3.2 No Compose, criar o volume da chave do playground (só leitura no front), passar `AGENT_API_KEY` aos dois serviços e preparar a pasta no `backend/Dockerfile`. Conferir com `docker compose config` e com a task 4.1
- [ ] 3.3 No `vite.config.ts`, ler a chave a cada requisição quando `AGENT_API_KEY` está vazia e `BACKEND_URL` é local. Conferir com testes da escolha da chave, `npm run typecheck`, `npm run build` sem a chave em `dist/` e uma execução real com o front iniciado antes do backend

## 4. Conferência e documentação

- [ ] 4.1 Subir o Compose em um projeto separado, com o LLM simulado, portas livres e só a chave do provedor no `.env`: o chat responde, continua depois de recriar só o backend, e o container do front não tem os dados nem a chave dos segredos. Repetir com um `.env` antigo, com as três variáveis
- [ ] 4.2 Conferir que a imagem única continua funcionando sem `AGENT_API_KEY` e guarda `secrets.key` em `/data` ao criar um canal com um Telegram simulado
- [ ] 4.3 Reorganizar o `.env.example` e atualizar o início rápido, `docs/guide/configuration`, `docs/guide/running`, `docs/deployment` (inglês e português) e `frontend/README.md`, com a recomendação para PostgreSQL, serviços separados e backup. Conferir seguindo o início rápido em uma cópia limpa do repositório
- [ ] 4.4 Rodar `./gradlew test`, `npm test` e o `scripts/export-public.py` em um clone temporário do repositório público, sem erros
- [ ] 4.5 Atualizar `docs/prds/04-zero-config-secrets.md` e rodar `openspec validate zero-config-secrets --strict` sem erros

## Workflow follow-up

- Testar o início rápido em uma máquina Windows, junto do teste pendente da mudança `windows-and-proxy-fixes`.
- Arquivar a mudança com `/opsx:archive`.
