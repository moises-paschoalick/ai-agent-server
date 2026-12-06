# Spec Delta

## ADDED Requirements

### Requirement: Imagens da mensagem do usuário enviadas ao modelo
Ao enviar o histórico, o motor SHALL mandar cada mensagem do usuário com imagem como uma única mensagem com o texto (quando houver) seguido das imagens, na ordem gravada, com o tipo MIME de cada uma. Isso vale em todas as chamadas seguintes da conversa, e não só na que recebeu a imagem.

#### Scenario: Texto e imagem
- **WHEN** a conversa tem a mensagem do usuário "o que é isto?" com uma imagem PNG e o motor é executado
- **THEN** o modelo recebe uma mensagem do usuário com o texto "o que é isto?" e a imagem PNG

#### Scenario: Turno seguinte
- **WHEN** depois da resposta o usuário envia "e a cor?" sem imagem
- **THEN** o modelo recebe de novo a primeira mensagem com a imagem, a resposta anterior e "e a cor?"

#### Scenario: Só imagem
- **WHEN** a mensagem do usuário tem uma imagem e nenhum texto
- **THEN** o modelo recebe uma mensagem do usuário só com a imagem

### Requirement: Modelo sem suporte a imagem
Quando o provedor recusar a chamada por causa de uma imagem, o motor SHALL tratar o erro como os demais erros do provedor, sem verificar antes se o modelo aceita imagens.

#### Scenario: Provedor recusa a imagem
- **WHEN** o modelo escolhido não aceita imagens e o provedor responde 400 a uma chamada com imagem
- **THEN** a execução termina com o erro do provedor traduzido como nos demais erros, e a mensagem do usuário continua gravada
