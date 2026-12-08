# Spec Delta

## ADDED Requirements

### Requirement: Proxy acompanha o endereço do backend
Na imagem do front, o proxy de `/api` SHALL voltar a alcançar o backend em até 10 segundos depois que o nome de `BACKEND_URL` passa a apontar para outro endereço e o backend está no ar, sem reiniciar o front. O servidor DNS SHALL ser o configurado no próprio container, em IPv4 ou IPv6. `BACKEND_URL` é esquema, host e porta, sem caminho nem barra no fim.

#### Scenario: Backend recriado com outro IP
- **WHEN** o container do backend é recriado, recebe outro IP e fica saudável
- **THEN** em até 10 segundos uma chamada a `/api` é respondida pelo backend novo, sem reiniciar o front

#### Scenario: Backend fora do ar por um tempo
- **WHEN** o backend para, o front recebe chamadas a `/api` e depois o backend volta
- **THEN** as chamadas feitas durante a parada respondem 502, e as feitas depois da volta são atendidas

#### Scenario: Front iniciado antes do backend
- **WHEN** o front inicia quando o nome do backend ainda não existe no DNS e o backend sobe depois
- **THEN** o front continua no ar, e `/api` passa a responder sem reiniciá-lo

#### Scenario: DNS em IPv6
- **WHEN** o container do front tem só um servidor DNS IPv6, como na rede privada da Railway
- **THEN** o front inicia e usa esse servidor para encontrar o backend

#### Scenario: Caminho e parâmetros preservados
- **WHEN** o navegador envia `GET /api/threads?limit=2&q=a%20b%26c`
- **THEN** o backend recebe `GET /threads?limit=2&q=a%20b%26c`
