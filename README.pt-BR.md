[Read in English](README.md)

# Agent Server

Rode agentes de IA na sua infraestrutura. Crie e teste assistentes no playground web e use seus assistentes pela aplicação, pelo Telegram, pelo WhatsApp ou por um chat no seu site.

* Escolha modelos da OpenAI, Anthropic, Gemini, OpenRouter e de outros provedores compatíveis com a API da OpenAI.
* Use a API síncrona `/chat` com streaming ou as rotas `/v1` para clientes da Assistants API. Veja o [guia de compatibilidade](docs/guide/assistants-api.pt-BR.md).
* Execute tools na sua aplicação ou crie fluxos no servidor para consultar APIs HTTP e PostgreSQL.
* Responda com os seus documentos: os assistants pesquisam em [bases de conhecimento](docs/guide/knowledge-bases.pt-BR.md) com arquivos PDF, TXT e Markdown. Precisa de PostgreSQL com pgvector.
* Conecte [servidores MCP](docs/guide/mcp.pt-BR.md), como o Exa para busca na web, e escolha quais tools cada assistant pode chamar.

![Demonstração com um PDF no playground, uma chamada de tool executada pelo cliente e a conversa continuando em uma simulação do Telegram](.github/assets/demo.gif)

## Instalação com agente de código

Copie e cole este prompt no Codex, Claude Code ou outro agente com acesso ao terminal da máquina onde você quer rodar o Agent Server.

```text
Instale e inicie o Agent Server localmente para mim. Reaproveite o checkout
atual se ele já for um clone de
https://github.com/moises-paschoalick/ai-agent-server. Caso contrário, clone
esse repositório em um novo diretório.

Confira se Git, Docker e Compose v2 estão disponíveis e se o Docker está
rodando. Se algo estiver faltando, diga o que instalar ou iniciar. Leia
docker-compose.yml e .env.example para identificar as opções deste checkout.
Preserve o .env existente, as alterações locais e os volumes do Docker. Publique
as portas apenas em 127.0.0.1 usando a configuração local ou um arquivo de
sobrescrita do Compose. Confira a configuração efetiva antes de iniciar.

Execute docker compose up -d --build com a configuração escolhida. Confira se
o GET /health da API responde com sucesso e se o playground abre. Informe os
dois endereços e explique como entrar se houver login. Peça que eu cadastre
minha chave do provedor no playground, em Configuration → Settings. Mantenha
as credenciais fora da conversa e informe se algo impedir a instalação.
```

## Início rápido

Com Docker e Compose v2, rode na raiz do repositório.

```bash
docker compose up -d --build
```

Abra o playground em http://localhost:3947, entre com `admin` / `admin` e cadastre a chave do provedor em **Configuration → Settings**. A API fica em http://localhost:8947. Para clientes externos da API, defina `AGENT_API_KEYS` no `.env` usando o [`.env.example`](.env.example) como referência.

Por padrão, as duas portas aceitam conexões apenas desta máquina. Consulte o [guia de execução](docs/guide/running.pt-BR.md) antes de abrir o acesso na rede.

## Documentação

* [Configuração e provedores](docs/guide/configuration.pt-BR.md) · [Deploy](docs/deployment.pt-BR.md) · [Desenvolvimento](docs/guide/development.pt-BR.md)
* [API síncrona](docs/guide/sync-api.pt-BR.md) · [Compatibilidade com a Assistants API](docs/guide/assistants-api.pt-BR.md) · [OpenAPI e Postman](docs/collection/)
* [Telegram](docs/guide/telegram.pt-BR.md) · [WhatsApp](docs/guide/whatsapp.pt-BR.md) · [Chat web](docs/guide/web-channel.pt-BR.md) · [Fluxos de tools](docs/guide/tool-flows.pt-BR.md) · [Bases de conhecimento](docs/guide/knowledge-bases.pt-BR.md) · [Servidores MCP](docs/guide/mcp.pt-BR.md) · [Exemplos de clientes](examples/README.pt-BR.md)

[Apache License 2.0](LICENSE)
