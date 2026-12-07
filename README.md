# FeriaFlow API

Gestão de férias · Java 25 · Spring Boot 4 · PostgreSQL · Flyway · JWT.
Front-end: repositório `feriaflow-frontend`.

## Como rodar

```powershell
# 1) Gera o .env (segredo JWT forte, CORS, admin inicial) e o .env.local do front, e testa a conexão
.\scripts\configurar-ambiente.ps1          # Linux/macOS: ./scripts/configurar-ambiente.sh

# 2a) Docker (lê o .env sozinho)
docker compose up --build

# 2b) ou local com Maven (banco no Docker)
docker compose up -d db
.\scripts\configurar-ambiente.ps1 -AplicarNaSessao
.\mvnw.cmd spring-boot:run
```

Verificar se subiu: `curl http://localhost:8080/actuator/health` → `{"status":"UP"}`
(o Actuator expõe **somente** `health`, sem detalhes). Swagger: `http://localhost:8080/swagger-ui.html`.

### Variáveis de ambiente

| Variável | Padrão | Observação |
|---|---|---|
| `JWT_SECRET` | — | **Obrigatória**, 32+ caracteres. |
| `BOOTSTRAP_ADMIN_EMAIL` / `_SENHA` / `_NOME` | — | Cria o 1º ADMIN **só se não houver nenhum usuário**. |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Origem(ns) do front, separadas por vírgula. |
| `FRONTEND_URL` | `http://localhost:5173` | Links nos e-mails de notificação. |
| `APP_TIMEZONE` | `America/Sao_Paulo` | Define o "hoje" das regras. |
| `CLT_HABILITADO` | `true` | Liga as regras da CLT. |
| `REGISTRO_PUBLICO_HABILITADO` | `true` | Cadastro por conta própria (cria COLABORADOR sem setor). |
| `FERIAS_MAX_DIAS` | `30` | Máximo de dias por solicitação. |
| `FERIADOS_CONSULTAR_API` | `true` | BrasilAPI; se cair, usa cálculo local. |
| `NOTIFICACOES_HABILITADAS`, `NOTIFICACOES_EMAIL`, `NOTIFICACOES_WEBHOOK_URL`, `SPRING_MAIL_*` | desligadas | E-mail e Slack/Teams. |
| `SEED_HABILITADO`, `SEED_SENHA` | `false`, `Ferias@2026` | **Só desenvolvimento**: usuários de teste. |

## Usuários de teste (seed)

Ligue com `SEED_HABILITADO=true` (o perfil `local` já liga). Recusa-se a rodar com perfil `prod`. É idempotente
e cria tudo pelos mesmos serviços/DTOs da API (senha forte, e-mail, admissão não futura...), com auditoria.
**Senha de todos: `Ferias@2026`** (mude com `SEED_SENHA`).

| Perfil | Nome | E-mail | Setor | Para testar |
|---|---|---|---|---|
| ADMIN | Helena Duarte | helena.admin@feriaflow.local | Recursos Humanos | Admin que também pede férias (outro ADMIN precisa aprovar) |
| ADMIN | Ricardo Menezes | ricardo.admin@feriaflow.local | — | Administração, relatórios, auditoria |
| ADMIN | Paula Siqueira | paula.admin@feriaflow.local | — | Segundo ADMIN (regra do último ADMIN) |
| GESTOR | Gustavo Almeida | gustavo.gestor@feriaflow.local | Tecnologia (limite 2) | Aprovar/rejeitar, calendário, delegar |
| GESTOR | Marina Teixeira | marina.gestor@feriaflow.local | Financeiro (limite 1) | Limite 1: segundo pedido no mesmo período é barrado |
| GESTOR | Carlos Eduardo Lima | carlos.gestor@feriaflow.local | Operações (limite 2) | Ser substituído por delegação |
| COLABORADOR | Ana Beatriz Souza | ana.colaboradora@feriaflow.local | Tecnologia | Admissão 2020: vários períodos aquisitivos |
| COLABORADOR | Bruno Henrique Costa | bruno.colaborador@feriaflow.local | Financeiro | Admissão há 18 meses: exatamente 1 período |
| COLABORADOR | Camila Ferreira Rocha | camila.colaboradora@feriaflow.local | Operações | Admissão há 6 meses: **ainda não pode pedir férias** (CLT) |

O setor "Recursos Humanos" fica sem gestor de propósito: só um ADMIN decide os pedidos dele.

## Endpoints (resumo)

Erros seguem `ProblemDetail` com campo `codigo` estável (ex.: `LIMITE_SETOR_ATINGIDO`).

| Área | Rotas | Quem |
|---|---|---|
| Conta | `POST /api/auth/login`, `POST /api/auth/registrar`, `GET /api/auth/config`, `GET/PUT /api/auth/me`, `PUT/DELETE /api/auth/me/foto`, `POST /api/auth/alterar-senha` | público / autenticado |
| Usuários | `/api/usuarios` (CRUD, filtros, paginado), `PUT /{id}/senha`, `GET /{id}/saldo` | ADMIN |
| Setores | `/api/setores` (CRUD), `PUT /{id}/gestor`, `GET /meus`, `GET /geridos`, `GET /{id}/membros`, `PATCH /{id}/limite`, `GET /{id}/calendario(.ics)` | ADMIN / gestor do setor |
| Férias | `POST /api/ferias`, `GET /minhas(.ics)`, `GET /verificar`, `GET /saldo`, `PATCH /{id}/cancelar`, `GET /{id}/ics` | autenticado |
| Decisão | `GET /api/ferias/pendentes`, `PATCH /{id}/aprovar`, `PATCH /{id}/rejeitar` | gestor, substituto com delegação vigente, ADMIN |
| Delegação | `GET/POST /api/delegacoes`, `DELETE /{id}` | gestor titular / ADMIN |
| Feriados | `GET /api/feriados?ano=`, `POST`, `DELETE /{id}` | autenticado / ADMIN |
| Relatórios | `GET /api/relatorios/ferias`, `GET /ferias/exportar?formato=PDF\|XLSX` | ADMIN (geral) / gestor (do setor) |
| Auditoria | `GET /api/auditoria` | ADMIN |

## Regras principais

- **Concorrência**: solicitar, cancelar, aprovar, rejeitar e alterar limite tomam primeiro o lock pessimista
  do setor (`SELECT ... FOR UPDATE`) e só então leem o estado que decide. Nenhuma chamada de rede é feita com o lock.
- **Limite por dia**: só férias aprovadas ocupam vaga; pendentes disputam a vaga na aprovação.
- **CLT**: 30 dias por período aquisitivo de 12 meses; até 3 frações (uma ≥ 14 dias, nenhuma < 5); início vedado
  nos 2 dias antes de feriado ou fim de semana (feriados: BrasilAPI + locais, com plano B calculado).
- Ninguém decide a própria solicitação. O substituto decide pedidos, mas não altera limite nem delega.
- Usuários não são excluídos (desativam). Não se rebaixa/desativa o último ADMIN nem quem é gestor de setor.

## Testes

```powershell
.\mvnw.cmd test
```

Unitários (regras puras, serviços com Mockito) + integração com **Testcontainers/PostgreSQL** (precisa de Docker;
sem Docker os ITs são ignorados): concorrência de aprovações, fluxo completo da API por HTTP e o seed de teste.