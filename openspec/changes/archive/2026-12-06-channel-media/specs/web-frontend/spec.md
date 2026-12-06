# Spec Delta

## ADDED Requirements

### Requirement: Configuração de mídia do canal
A etapa **1. Message** SHALL permitir ligar a leitura de áudio e a de imagem, escolhendo o modelo de cada uma. A etapa **3. Output** SHALL permitir escolher quando responder em áudio, o modelo e a voz. Os nós do fluxo mostram o que está ligado, e a tela avisa que a mídia é enviada ao provedor do modelo e tem custo.

#### Scenario: Ligar a transcrição
- **WHEN** o usuário liga o áudio em **1. Message**, escolhe o modelo e salva
- **THEN** o nó mostra que o canal aceita áudio

#### Scenario: Escolher o modelo de imagem
- **WHEN** o usuário abre a lista de modelos de imagem
- **THEN** a lista oferece os modelos que aceitam imagem

#### Scenario: Responder em áudio
- **WHEN** o usuário escolhe responder em áudio em **3. Output**
- **THEN** os campos de modelo e voz aparecem e são obrigatórios

### Requirement: Mídia no acompanhamento
A lista de mensagens SHALL indicar, em texto e não só por ícone, quando a mensagem veio de um áudio ou de uma imagem, e mostrar o texto extraído. Uma resposta enviada sem o áudio pedido mostra o motivo.

#### Scenario: Áudio transcrito
- **WHEN** um áudio foi transcrito
- **THEN** a linha mostra que a mensagem era um áudio e a sua transcrição

#### Scenario: Áudio de saída falhou
- **WHEN** a resposta foi enviada em texto e a voz falhou
- **THEN** a etapa 3 mostra `sent`, e o usuário consegue ler o motivo da falha do áudio
