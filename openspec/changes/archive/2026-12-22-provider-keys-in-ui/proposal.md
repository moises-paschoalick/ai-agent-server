# Proposal

## Why

A chave da OpenAI só pode ser definida por variável de ambiente, e o servidor não inicia sem a chave do provedor padrão. Quem quer só experimentar precisa editar um arquivo e reiniciar antes de ver a primeira tela.

## What Changes

- **Iniciar sem provedor:** o servidor sobe sem nenhuma chave. Até haver uma, as chamadas ao modelo respondem com um erro que diz o que falta, e o playground leva à tela de configuração.
- **Tela de provedores:** definir, trocar e remover a chave dos provedores já declarados (OpenAI, Anthropic, Gemini, OpenRouter e xAI). A mudança vale na hora, sem reiniciar.
- **Conferência:** a chave é testada no provedor antes de ser salva, e a tela mostra o motivo da recusa.
- **Guarda:** a chave é gravada cifrada e nunca volta inteira pela API. A tela mostra só uma parte, para reconhecê-la.
- **Precedência:** uma chave definida por variável de ambiente prevalece, e a tela a mostra como somente leitura.
- **Modelo padrão:** quando o provedor padrão não tem chave e outro tem, a pessoa escolhe o modelo padrão na tela.

**Fora do escopo:** cadastrar provedores novos ou mudar a URL base pela tela; chaves por usuário ou por assistant; limites de gasto.

## Capabilities

### New Capabilities
- `provider-keys`: cadastro, conferência, proteção e precedência das chaves de provedor definidas pela API.

### Modified Capabilities
- `llm-providers`: iniciar sem chave no provedor padrão e ativar ou desativar provedores com o servidor em execução.
- `web-frontend`: tela de provedores e aviso quando nenhum está configurado.

## Impact

- **Depende de `zero-config-secrets`:** a chave do provedor é cifrada com a chave dos segredos, que precisa existir sem configuração.
- **Backend:** `ProviderRegistry` monta os provedores uma única vez, e `ModelDiscovery`, `AudioGateway` e a geração de imagens guardam as configurações do início. Todos precisam acompanhar a troca, inclusive os caches de modelos.
- **Armazenamento:** novo registro nos dois modos (arquivos e PostgreSQL), com migração.
- **API:** rotas novas, protegidas pela mesma chave das outras.
- **Segurança:** sem `FRONTEND_USER` e `FRONTEND_PASSWORD`, qualquer pessoa com acesso ao playground pode trocar a chave. A chave não pode aparecer em logs, erros ou auditoria.

## Open Questions

- Sem autenticação no playground, a tela deve aceitar a chave e só avisar, ou recusar fora do uso local? Decidir no design.
