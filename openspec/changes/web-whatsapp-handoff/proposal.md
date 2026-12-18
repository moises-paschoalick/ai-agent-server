# Passagem do chat Web para o WhatsApp (rascunho)

Status: rascunho para não perder a ideia. Depende de `whatsapp-channel`. Sem design, specs e tasks ainda.

## Ideia

O visitante começa no chat Web; o assistant pede nome e telefone; a conversa continua no WhatsApp, com o mesmo histórico.

## Decisões já tomadas

- **Quem manda a primeira mensagem no WhatsApp é a pessoa**, não o servidor. O telefone digitado no chat não é verificado: mandar a conversa para ele faria um desconhecido receber mensagens, ou mostraria a conversa do site ao dono daquele número. E responder a quem escreveu cai na janela de 24 horas, sem template.
- **Código de uso único**: 6 caracteres de um alfabeto sem ambíguos (`ABCDEFGHJKMNPQRSTUVWXYZ23456789`), válido por 15 minutos, guardado só como SHA-256, usado uma vez (`UPDATE ... WHERE used_at IS NULL AND expires_at > now RETURNING ...`), com limite de tentativas por número.
- **Link montado pelo servidor**, nunca pelo modelo: `https://wa.me/<número só com dígitos>?text=<"Olá! Quero continuar meu atendimento. Código: K7PX3M" codificado>`. A consulta de estado da mensagem traz `handoff: {url, expires_at}` e o widget mostra o botão "Continuar no WhatsApp".
- **No WhatsApp**, o canal procura o código no texto (`\b[A-HJKMNP-Z2-9]{6}\b`), e com código válido liga o contato à mesma pessoa e à mesma thread do visitante. Sem código, conversa nova; número igual a um telefone salvo e não verificado não revela nada.

## Peças novas

- Tabela `people` (id, nome, telefone E.164, consentimento, data) e `person_id` em `channel_contacts`.
- Tool interna `save_contact`, chamada pelo assistant quando a pessoa informa nome e telefone; o servidor valida e grava.
- Tabela `handoff_codes` (`code_hash`, `channel_id`, `contact_id`, `person_id`, `expires_at`, `used_at`).
- Regra de threads: hoje uma thread não pode ser de dois contatos; passa a aceitar contatos da mesma pessoa verificada.

## LGPD

Nome e telefone são dados pessoais: pedir consentimento ("Posso continuar pelo WhatsApp?"), registrar finalidade, aplicar retenção em `people` e permitir apagar a pessoa.
