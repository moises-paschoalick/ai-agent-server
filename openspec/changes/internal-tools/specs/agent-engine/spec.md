# Spec Delta

## ADDED Requirements

### Requirement: Execução de ferramentas internas
Quando o modelo pedir uma ferramenta interna oferecida à execução, o motor SHALL executá-la no servidor, no mesmo turno das system tools, gravar o resultado em texto como resultado da tool e chamar o modelo de novo, sem devolver a chamada ao cliente. As rodadas com ferramenta interna contam no limite `agent.engine.max-tool-rounds`.

#### Scenario: Imagem e depois texto
- **WHEN** o modelo pede `generate_image` e, depois do resultado, responde "Aqui está o gato."
- **THEN** a execução termina com a mensagem "Aqui está o gato.", e o histórico tem o pedido da tool, o resultado em texto e a resposta

#### Scenario: Ferramenta interna e tool do cliente no mesmo turno
- **WHEN** o modelo pede `generate_image` e uma tool dinâmica na mesma resposta
- **THEN** `generate_image` é executada e gravada, e a execução termina pedindo a tool dinâmica ao cliente

### Requirement: Mídia gerada anexada à resposta
Ao gravar uma resposta em texto do assistente, o motor SHALL anexar a ela, na ordem em que foram geradas, as imagens produzidas por ferramentas internas desde a última mensagem visível (do usuário ou resposta do assistente). As imagens continuam ligadas ao resultado da tool que as produziu. O modelo não recebe as imagens geradas de volta como imagem.

#### Scenario: Resposta com a imagem gerada
- **WHEN** o modelo gera uma imagem com `generate_image` e depois responde em texto
- **THEN** a resposta do assistente gravada tem essa imagem, e a mensagem anterior do usuário não muda

#### Scenario: Depois de uma tool do cliente
- **WHEN** o modelo gera uma imagem, pede uma tool do cliente no mesmo turno e responde em texto depois do `POST /tools/result`
- **THEN** a resposta em texto tem a imagem gerada antes da tool do cliente

#### Scenario: Turno seguinte
- **WHEN** o usuário envia outra mensagem depois da resposta com a imagem
- **THEN** o modelo recebe a resposta anterior só como texto, sem a imagem gerada
