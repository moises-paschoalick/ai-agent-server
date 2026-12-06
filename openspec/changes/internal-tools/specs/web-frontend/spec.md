# Spec Delta

## ADDED Requirements

### Requirement: Imagens geradas na resposta
O front SHALL mostrar as imagens da resposta do assistente (o `images` da resposta `message`, com ou sem streaming) como miniaturas na própria resposta, assim que ela chega e também ao reabrir a thread, com a mesma ampliação das imagens enviadas.

#### Scenario: Pedir uma imagem
- **WHEN** o usuário pede "gere uma imagem de um gato" e o assistente responde com uma imagem gerada
- **THEN** a resposta aparece com o texto e a miniatura da imagem, sem recarregar a thread

#### Scenario: Ampliar a imagem gerada
- **WHEN** o usuário clica na miniatura da imagem gerada
- **THEN** a imagem abre ampliada na própria página
