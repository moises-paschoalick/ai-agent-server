# Proposal

## Why

Para rodar localmente, a pessoa precisa gerar uma chave com `openssl`, repetir o mesmo valor em `AGENT_API_KEYS` e `AGENT_API_KEY` e, para usar o Telegram, gerar outra em `AGENT_SECRETS_KEY`. São três variáveis e dois comandos que o servidor pode resolver sozinho, e `openssl` nem sempre existe no Windows.

## What Changes

- **Chave do playground:** quando não é informada, é gerada e compartilhada entre o backend e o proxy do front, no compose e sem Docker. A imagem única já faz isso.
- **Uma variável só:** `AGENT_API_KEYS` fica para as chaves dos clientes externos e passa a ser opcional. `AGENT_API_KEY` sai do `.env.example`, mas continua valendo, e o backend passa a aceitá-la sem repetir o valor em `AGENT_API_KEYS`.
- **Chave dos segredos:** sem `AGENT_SECRETS_KEY`, o servidor gera uma ao guardar o primeiro segredo e a mantém no diretório de dados. Os canais do Telegram funcionam sem configuração.
- **Variáveis têm precedência:** quem já define as chaves não percebe diferença.
- **Chave perdida:** se já houver segredos cifrados e a chave não estiver disponível, os canais afetados mostram o que falta. Uma chave nova só é gerada quando a pessoa digita um token de novo, nunca ao iniciar.
- **`.env.example` e documentação:** o início rápido pede só a chave do provedor, e as opções avançadas ficam separadas.

**Fora do escopo:** chave do provedor pela tela (mudança `provider-keys-in-ui`); criar e revogar chaves de API pela tela; rotação da chave dos segredos.

## Capabilities

### New Capabilities
- `server-secrets`: geração, guarda, precedência e perda das chaves que o próprio servidor usa.

### Modified Capabilities
- `api-auth`: a chave do playground é aceita sem estar em `AGENT_API_KEYS`, e muda o comportamento sem chaves configuradas.
- `telegram-channel`: criar canais deixa de exigir `AGENT_SECRETS_KEY`.
- `delivery`: o compose sobe só com a chave de um provedor.
- `web-frontend`: de onde o proxy lê a chave.

## Impact

- **Backend:** `ApiKeys`, `SecretCipher` e as mensagens de `ChannelService`.
- **Front e entrega:** `vite.config.ts`, imagens do front e do backend, `docker-compose.yml` e `.gitignore`. A imagem única já gera a chave do playground e não muda.
- **Segurança:** o container do front só pode enxergar a chave do playground, nunca a dos segredos. As chaves geradas não aparecem em logs nem no navegador, e os arquivos só podem ser lidos pelo servidor.
- **Front e backend em serviços separados**, como na Railway: não há disco em comum, então `AGENT_API_KEY` continua necessária, com o mesmo valor nos dois.
- **Deploy:** com `AGENT_STORE=postgres` e disco que não persiste, a chave gerada se perde a cada deploy, e os tokens dos bots precisam ser digitados de novo. Nesse caso, `AGENT_SECRETS_KEY` continua recomendada na documentação.
- **Backup:** a chave gerada fica ao lado dos dados no armazenamento em arquivos. Quem copia o diretório inteiro leva as duas coisas.
