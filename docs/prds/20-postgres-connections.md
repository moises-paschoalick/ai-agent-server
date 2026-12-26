# 20. Conexões Postgres mais fáceis de corrigir

- **Mudança:** a definir (sugestão: `connection-fixes`)
- **Origem:** conexão de um banco da Railway e de um projeto do Supabase, em 19/12/2026
- **Depende de:** [`table-viewer`](12-table-viewer.md)

## Problema

- Uma senha com `#`, como `teste#123`, quebra a URL colada: tudo depois do `#` é ignorado.
- Na tela de Databases, uma conexão com erro não pode ser editada nem removida. Editar só é possível pelo nó de um fluxo, e remover, só pela API.
- No Supabase, o endereço **Direct connection** só funciona por IPv6, e o teste respondeu apenas "Network is unreachable". O aviso sobre isso fica em letra pequena, no fim do formulário.

## Andamento

- [x] Ideia registrada
- [ ] Proposta, specs, design e tasks (`/opsx:propose connection-fixes`)
- [ ] Implementação
- [ ] Conferência dos itens abaixo
- [ ] Arquivamento

## Itens do PRD

### 1. URL com caracteres especiais

- [ ] Ao colar uma URL que não pode ser lida, converter usuário e senha para URL encoding e preencher os campos
- [ ] Aceitar como está uma URL que já vem codificada (`%23`), sem codificar de novo
- [ ] Quando não der para saber onde a senha termina, pedir a senha no campo próprio em vez de adivinhar

### 2. Editar e remover a conexão

- [ ] Em Databases, botões de **Edit** e **Remove** em cada conexão, também quando ela está com erro
- [ ] Na mensagem de erro, um atalho **Edit connection** que abre o formulário preenchido, sem a senha
- [ ] Depois de salvar, tentar conectar de novo
- [ ] **Remove** pede confirmação e, se um fluxo usa a conexão, mostra quais

### 3. Passo a passo do Supabase no painel

- [ ] Ao escolher **Supabase**, mostrar os passos no topo do formulário: abrir **Connect**, escolher **Session pooler**, copiar a URI, colar aqui e digitar a senha do banco
- [ ] Explicar qual é a senha (a do banco, não a do login nem as chaves `anon` e `service_role`) e onde criar outra
- [ ] Ao colar ou digitar `db.<ref>.supabase.co`, avisar antes do teste que esse endereço é só IPv6 e pedir o do Session pooler
- [ ] Ao colar uma URI com `[YOUR-PASSWORD]` ou `[YOUR-DATABASE-PASSWORD]`, deixar a senha vazia e pedir que seja digitada
- [ ] Trocar erros conhecidos por uma explicação: sem rede por IPv6, usuário sem o `.<ref>` e senha recusada
- [ ] Link **Ver o passo a passo** para o artigo da documentação

### 4. Artigo na documentação, com imagens

- [ ] `docs/guide/supabase.md` e `docs/guide/supabase.pt-BR.md`, com um link no guia de fluxos e no README
- [ ] Conteúdo: copiar a URI, criar a conexão, criar o usuário só de leitura, Row Level Security, Session e Transaction pooler, erros comuns
- [ ] Imagens: o botão **Connect**, a escolha do **Session pooler**, onde trocar a senha do banco, o formulário preenchido, o teste com sucesso e as tabelas em Databases
- [ ] Imagens de um projeto de teste, sem senha, código do projeto ou dados reais

## Já existe

- `PUT` e `DELETE /flow-connections/{id}`. O `DELETE` já recusa uma conexão em uso e diz quais fluxos a usam.
- O formulário de edição (`ConnectionForm`), usado no nó do fluxo.
- O botão **Supabase** do formulário e a seção "Conectar ao Supabase" do [guia de fluxos](../guide/tool-flows.pt-BR.md), sem imagens.

## Como conferir

- [ ] Colar `postgresql://fluxos:teste#123@host:5432/dados` preenche a senha `teste#123`
- [ ] Colar a mesma URL com `%23` dá o mesmo resultado
- [ ] Senhas com `@`, `/`, `?`, `:` e `%` funcionam ou pedem o campo próprio
- [ ] Uma conexão com a senha errada pode ser corrigida em Databases e conecta em seguida
- [ ] Remover uma conexão em uso mostra os fluxos e não apaga nada
- [ ] Colar a URI da Direct connection do Supabase mostra o aviso sem precisar testar
- [ ] Alguém que nunca usou o Supabase conecta seguindo só o painel
- [ ] O artigo, em inglês e português, abre com todas as imagens no GitHub
