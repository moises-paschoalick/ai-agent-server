# Spec Delta

## ADDED Requirements

### Requirement: Chamadas na run da API
Ao abrir uma run em **Channels** › **API**, a tela SHALL mostrar, acima do log, uma seção **Calls** com as chamadas do programa em volta da run, mais antiga primeiro: hora, método, rota, status HTTP e duração; num grupo de consultas, quantas foram, por quanto tempo e o último status lido. A seção se atualiza com a lista enquanto a run não termina.

#### Scenario: Programa que não enviou o resultado
- **WHEN** uma run está em `requires_action` e o programa só a consultou depois disso
- **THEN** a seção mostra o grupo de consultas com o último status `requires_action` e nenhum envio de resultado depois dele
