# 2. Testar na sua máquina com um túnel

[← Configurar na Meta](01-configurar-na-meta.md) · [Índice](README.md) · [Próximo: problemas →](03-problemas-e-solucoes.md)

A Meta só chama um endereço `https` público, nunca `localhost`. O `cloudflared` cria esse endereço e o leva até o servidor local, de graça.

| | Túnel rápido | Túnel com nome |
| --- | --- | --- |
| Conta e domínio na Cloudflare | não precisa | precisa |
| Endereço | muda a cada vez que abre | fixo |
| O que fica público | **o painel inteiro**, atrás do login | só `/public/whatsapp/` |
| Quando usar | primeiro teste, por pouco tempo | testes frequentes |

## Antes: troque a senha do painel

Com o túnel rápido, qualquer pessoa com o endereço chega à tela de login. **Não abra o túnel com admin / admin.**

1. No `.env`, ponha uma senha forte em `FRONTEND_PASSWORD` (por exemplo, a saída de `openssl rand -hex 16`).
2. Confira que `AGENT_WHATSAPP_API_URL` não está no `.env`: ela aponta para o simulador.
3. Suba os containers:

   ```bash
   unset FRONTEND_USER FRONTEND_PASSWORD
   docker compose up -d
   ```

   O `unset` importa: se o seu terminal exporta essas variáveis, o Docker Compose usa as dele e **ignora as do `.env`**.
4. Em uma janela anônima, confirme que a senha antiga não entra.

## Instale o cloudflared

No Ubuntu ou Debian de 64 bits (amd64):

```bash
curl -L -o /tmp/cloudflared.deb https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64.deb
sudo dpkg -i /tmp/cloudflared.deb
```

## Túnel rápido, sem conta

```bash
cloudflared tunnel --url http://localhost:3947
```

Copie o endereço `https://....trycloudflare.com` que aparece e deixe o terminal aberto. Abra o painel por esse endereço, e a Callback URL já sai certa.

- **Fechou, mudou:** ao abrir de novo, o endereço é outro, e é preciso atualizar a Callback URL na Meta.
- **"failed to sufficiently increase receive buffer size":** pode ignorar.
- **"timeout: no recent network activity"** seguido de "Registered tunnel connection": ele caiu e voltou sozinho, com o mesmo endereço.
- Ao terminar, feche com `Ctrl+C`.

## Túnel com nome, com domínio

```bash
cloudflared tunnel login
cloudflared tunnel create agent-server
cloudflared tunnel route dns agent-server whatsapp.exemplo.com
```

Crie o `~/.cloudflared/config.yml` do [guia](../guide/whatsapp.pt-BR.md#o-endereço-público), que só deixa passar `/public/whatsapp/`, e rode:

```bash
cloudflared tunnel run agent-server
```

Abrir a raiz do domínio deve dar 404: só o webhook é público.

## Confira por fora

Com o endereço do túnel no lugar de `https://ENDERECO`:

```bash
curl -s -o /dev/null -w '%{http_code}\n' https://ENDERECO/api/v1/assistants
curl -s -o /dev/null -w '%{http_code}\n' -X POST -d '{}' https://ENDERECO/public/whatsapp/ID_DO_CANAL/webhook
```

| Chamada | Túnel rápido | Túnel com nome |
| --- | --- | --- |
| `/api/v1/assistants` | 401 (pede login) | 404 |
| webhook, sem assinatura | 401 | 401 |

O 401 no webhook é bom sinal: a chamada chegou ao canal, que a recusou por não vir da Meta.

## Fontes

- [Quick Tunnels](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/)
- [Arquivo de configuração do túnel](https://developers.cloudflare.com/tunnel/advanced/local-management/configuration-file/)
