# Proposal

## Why

Num checkout feito no Windows, os scripts e templates copiados para as imagens ficam com CRLF, e o container do front não sobe. Além disso, quando o container do backend é recriado com outro IP, o playground passa a responder 502 até o front ser reiniciado, porque o nginx resolve o endereço do backend só ao iniciar.

## What Changes

- **Finais de linha:** `.gitattributes` mantém `*.sh` e `*.template` com LF em qualquer sistema.
- **Imagens:** o build do front e o da imagem única (`Dockerfile` da raiz) funcionam mesmo com arquivos que já estão com CRLF no disco, e os scripts ficam executáveis.
- **Proxy do front:** o endereço do backend é resolvido de novo durante o uso, e não só ao iniciar. O servidor DNS vem do ambiente do container, sem endereço fixo: `127.0.0.11` só existe no Docker, e a mesma imagem roda na Railway.
- **Outros 502:** o backend também responde 502 quando o provedor do modelo ou o Telegram falham, e esse comportamento não muda.
- **`BACKEND_URL`:** na imagem do front, passa a ser só esquema, host e porta, sem caminho nem barra no fim, como em todos os exemplos da documentação.

**Fora do escopo:** CI em Windows; mudar os erros 502 que vêm do backend; scripts de inicialização para Windows.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `delivery`: as imagens são construídas e iniciam a partir de um checkout feito no Windows.
- `web-frontend`: o proxy volta a alcançar o backend depois que ele é recriado, sem reiniciar o front.

## Impact

- **Arquivos:** `.gitattributes`, `frontend/Dockerfile`, `frontend/nginx.conf.template`, `Dockerfile` e a documentação de `BACKEND_URL`.
- **Proxy:** com o endereço em variável, o nginx deixa de trocar o prefixo `/api/` sozinho. Caminho, query string, streaming e limite de 30 MB precisam continuar iguais.
- **Deploy:** conferir no Docker Compose e na rede privada da Railway, que usa IPv6.
- **API e banco:** nada muda.
