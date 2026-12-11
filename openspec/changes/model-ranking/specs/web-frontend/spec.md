## ADDED Requirements

### Requirement: Ordenação por custo-benefício, qualidade, popularidade e preço
O seletor de modelo SHALL ter "Sort by" com "Best value" (padrão), "Quality", "Popular" e "Price". Em todas, os favoritos vêm primeiro e os modelos só de texto antes dos que também geram imagem. "Quality" ordena pela inteligência, da maior para a menor; "Best value" pela inteligência dividida pelo preço; "Popular" pela posição no top semanal; "Price" do mais barato ao mais caro. Os modelos sem a informação usada pela ordem vêm no fim do grupo. A escolha fica guardada no navegador.

#### Scenario: Melhor custo-benefício
- **WHEN** dois modelos têm a mesma inteligência e um custa metade do outro
- **THEN** em "Best value" o mais barato vem antes

#### Scenario: Sem nota
- **WHEN** a ordem é "Quality" e um modelo não tem inteligência
- **THEN** ele vem depois dos que têm, no seu grupo

### Requirement: Gratuitos à parte
Os modelos de preço zero SHALL ficar numa seção "Free (for testing)", fechada por padrão, depois dos pagos, com o aviso de que costumam ter limite de uso baixo e qualidade menor e de que alguns provedores podem usar as conversas.

#### Scenario: Modelo gratuito
- **WHEN** o provedor lista um modelo com preço de entrada e de saída zero
- **THEN** ele aparece só na seção "Free (for testing)"

### Requirement: Nota e crédito no seletor
O card SHALL mostrar a inteligência, quando existe. Quando a listagem tiver `scores_info`, o rodapé do seletor SHALL creditar as fontes com link.

#### Scenario: Crédito no rodapé
- **WHEN** o seletor abre e a listagem tem `scores_info`
- **THEN** o rodapé mostra "Scores: Artificial Analysis, via OpenRouter", com links

### Requirement: Sugestões de áudio pela lista curada
As sugestões de modelo de transcrição e de voz, no painel lateral e no canal, SHALL vir de `GET /models/audio`, com os recomendados primeiro e marcados; qualquer nome continua podendo ser digitado.

#### Scenario: Recomendado primeiro
- **WHEN** o usuário abre as sugestões de modelo de transcrição
- **THEN** os recomendados aparecem primeiro, marcados

### Requirement: Aba Text primeiro
O seletor SHALL mostrar as abas na ordem **Text**, **Image**, **OCR** e **All**, e abrir em **Text**. **Text** SHALL reunir os modelos que respondem só em texto, aceitem ou não imagem na entrada; **All** inclui também os que geram imagem.

#### Scenario: Modelo que lê imagem e responde em texto
- **WHEN** o seletor abre com um modelo da Anthropic que aceita imagem na entrada
- **THEN** o modelo aparece na aba Text, que já vem selecionada, e também na aba Image

#### Scenario: Modelo que gera imagem
- **WHEN** um modelo tem imagem na saída
- **THEN** ele não aparece em Text e aparece em All
