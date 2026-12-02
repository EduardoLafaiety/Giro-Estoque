# Giro | Estoque e compras

Aplicação de gestão de estoque para pequenos comércios. O gerente cadastra produtos e fornecedores, cria e emite pedidos de compra e faz ajustes manuais. O operador registra entregas e saídas. Ambos consultam saldos, pedidos, histórico e alertas de reposição.

## Subir com Docker Compose

Pré-requisitos: Docker em execução e Docker Compose v2.24 ou superior.

```powershell
Copy-Item .env.example .env
docker compose up --build -d
docker compose ps
```

No Linux ou macOS, use `cp .env.example .env` para copiar a configuração. Acesse [Giro](http://localhost:5173). A API também está disponível na porta 8080 e o banco na porta 6543. As portas podem ser alteradas no `.env`. Para parar o ambiente e preservar os dados, rode `docker compose down`.

O exemplo usa o perfil `dev`, que disponibiliza produtos, fornecedores, um pedido inicial e estes acessos:

| Perfil | Usuário | Senha |
| --- | --- | --- |
| Gerente | `gerente` | `gerente-demo` |
| Operador | `operador` | `operador-demo` |

Para executar sem dados de demonstração, use um banco e volume separados, remova `dev` de `SPRING_PROFILES_ACTIVE` e defina `POSTGRES_PASSWORD`, `MANAGER_PASSWORD` e `OPERATOR_PASSWORD`. Os usuários podem ser renomeados por `MANAGER_USER` e `OPERATOR_USER`. Configure `SESSION_SECURE=true` quando usar HTTPS. As duas contas do MVP são configuradas por ambiente.

## Executar em desenvolvimento

Com Java 21, Node.js 24 e o banco do Compose:

```powershell
docker compose up -d db
cd backend
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:DB_URL = 'jdbc:postgresql://localhost:6543/estoque'
.\mvnw.cmd spring-boot:run
```

Em outro terminal:

```powershell
cd frontend
npm ci
npm run dev
```

O Vite encaminha `/api` para `http://localhost:8080`. Use `API_PROXY_TARGET` para alterar esse destino. Em Bash, use `export` para as variáveis e `./mvnw` para o Maven Wrapper. Pare os serviços `api` e `web` do Compose se estiverem usando as mesmas portas.

## Verificar

No Windows:

```powershell
cd backend
.\mvnw.cmd -B test
cd ../frontend
npm ci
npm run build
```

No Linux ou macOS, execute `./mvnw -B test`. Os testes sobem um PostgreSQL 17 descartável pelo Testcontainers. Você também pode informar `TEST_DB_URL`, `TEST_DB_USER` e `TEST_DB_PASSWORD` para usar um banco PostgreSQL dedicado aos testes.

## Demonstrar o fluxo

1. Entre como gerente. Em **Pedidos de compra**, abra o pedido inicial da Distribuidora Horizonte com 10 pacotes de **Café torrado 500 g** (SKU `CAF-001`) e clique em **Emitir pedido**. O produto começa com saldo zero e mínimo 2.
2. Saia pelo botão na barra lateral, entre como operador e abra o pedido. Em **Registrar recebimento**, informe **4**. O pedido deve ficar **Parcialmente recebido**, com **10** pedidas, **4** recebidas e **6** pendentes.
3. Registre a segunda entrega com **6**. O pedido deve ficar **Recebido**, com **10** recebidas e **0** pendentes.
4. Em **Movimentações**, clique em **Registrar saída**, selecione o café, informe **8** e use o motivo **Venda**.
5. Em **Produtos**, consulte o SKU `CAF-001` e confirme saldo **2**, mínimo **2** e situação **Repor**. Na **Visão geral**, o café aparece em **Atenção à reposição**. O histórico mostra as duas entradas ligadas aos respectivos recebimentos do pedido e a saída de 8.

Para repetir em um banco já utilizado, cadastre um produto com SKU novo, estoque mínimo 2 e um novo pedido de compra de 10 unidades para esse produto.

## API e consistência

- `GET /api/csrf` entrega o token e o nome do cabeçalho para mutações. `POST /api/login` recebe `username` e `password` no formato de formulário e cria uma sessão por cookie.
- As listagens `/api/products`, `/api/suppliers`, `/api/orders` e `/api/movements` aceitam `q`, `page` a partir de zero e `size` até 100. A resposta traz `items`, `page`, `size` e `hasNext`. Os filtros específicos são `low` (produtos), `status` (pedidos), `type` e `productId` (movimentos).
- Em `POST /api/orders/{id}/receipts`, envie uma chave UUID em `Idempotency-Key` para cada entrega e mantenha a mesma chave em tentativas da mesma solicitação. O corpo contém `items` com `itemId` e `quantity`. O primeiro envio retorna `201`; repetir os mesmos itens e quantidades retorna `200` com o mesmo `receiptId`. Reutilizar a chave do pedido com dados diferentes retorna `409`.
- A emissão parte de um rascunho. Rascunhos e pedidos emitidos sem recebimentos podem ser cancelados. Aceitar uma entrega parcial ou total grava o recebimento, os itens e seus movimentos em uma transação. Saídas e ajustes atualizam o saldo e gravam o movimento em uma transação. A condição do `UPDATE` do PostgreSQL impede que duas saídas consumam as mesmas unidades.
