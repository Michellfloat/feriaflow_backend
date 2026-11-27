# FeriaFlow API

API de gestão de férias — Java 25, Spring Boot 4, PostgreSQL, JWT.

## Como rodar

**Tudo via Docker:** `docker compose up --build` → API em `http://localhost:8080`, Swagger em `/swagger-ui.html`.

**Local (banco no Docker):**
```bash
docker compose up -d db
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```
O perfil `local` (somente dev) define um segredo JWT e cria o ADMIN `admin@feriaflow.local` / `Admin@12345`.

### Variáveis de ambiente

| Variável | Padrão | Observação |
|---|---|---|
| `JWT_SECRET` | — | **Obrigatória**, mínimo 32 caracteres. A API não sobe sem ela. |
| `JWT_EXPIRATION_MINUTES` | 60 | |
| `BOOTSTRAP_ADMIN_EMAIL` / `_SENHA` / `_NOME` | — | Cria o primeiro ADMIN **só se não houver nenhum usuário**. |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Lista separada por vírgula. |
| `APP_TIMEZONE` | `America/Sao_Paulo` | Define o "hoje" das validações. |
| `FERIAS_MAX_DIAS` | 30 | Máximo de dias por solicitação. |
| `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` | localhost / postgres | |

## Endpoints

Erros seguem `ProblemDetail` com um campo `codigo` estável (ex.: `LIMITE_SETOR_ATINGIDO`).

| Método | Rota | Quem | Descrição |
|---|---|---|---|
| POST | `/api/auth/login` | público | Retorna JWT + dados do usuário |
| GET | `/api/auth/me` | autenticado | Usuário logado |
| POST | `/api/auth/alterar-senha` | autenticado | Troca a própria senha |
| POST/GET | `/api/usuarios` | ADMIN | Criar / listar (filtros `busca,setorId,perfil,ativo`, paginado) |
| GET/PUT | `/api/usuarios/{id}` | ADMIN | Detalhe / atualizar (perfil, setor, ativo) |
| PUT | `/api/usuarios/{id}/senha` | ADMIN | Redefinir senha |
| POST/GET | `/api/setores` | ADMIN | Criar / listar |
| PUT/DELETE | `/api/setores/{id}` | ADMIN | Atualizar / excluir |
| PUT | `/api/setores/{id}/gestor` | ADMIN | Definir gestor do setor |
| GET | `/api/setores/meus`, `/api/setores/{id}` | autenticado | Setores que gere / a que pertence |
| PATCH | `/api/setores/{id}/limite` | GESTOR do setor, ADMIN | Limite de férias simultâneas |
| GET | `/api/setores/{id}/calendario?inicio=&fim=` | GESTOR do setor, ADMIN | Timeline: férias + ocupação por dia |
| POST | `/api/ferias` | autenticado c/ setor | Solicitar férias |
| GET | `/api/ferias/minhas?status=` | autenticado | Meus pedidos |
| GET | `/api/ferias/verificar?inicio=&fim=` | autenticado | Pré-validação (dias + se seria aceito) |
| PATCH | `/api/ferias/{id}/cancelar` | dono | Só enquanto `PENDENTE` |
| GET | `/api/ferias/pendentes?setorId=` | GESTOR, ADMIN | Fila de aprovações |
| PATCH | `/api/ferias/{id}/aprovar` | GESTOR do setor, ADMIN | |
| PATCH | `/api/ferias/{id}/rejeitar` | GESTOR do setor, ADMIN | Body `{ "motivo": "..." }` obrigatório |

## Regras de negócio e decisões

- **Concorrência:** `solicitar`, `cancelar`, `aprovar`, `rejeitar` e alteração de limite adquirem primeiro o
  `PESSIMISTIC_WRITE` do setor (`SetorRepository.findByIdWithLock`) e só depois lêem o estado que decide.
- **Limite por dia, não por pedido:** o limite é verificado dia a dia (`OcupacaoCalculator`).
- **Só férias `APROVADA` ocupam vaga.** Pendentes disputam a vaga na hora da aprovação (que revalida o limite).
  Consequência: vários pendentes podem coexistir no mesmo período; ao aprovar um, os demais podem passar a falhar
  com 409 e o gestor deve rejeitá-los.
- Ninguém decide a própria solicitação (gestor → precisa de ADMIN; ADMIN → precisa de outro ADMIN).
- Cancelamento: só o dono, só `PENDENTE`. Pedido alheio retorna 404.
- O limite do setor pode ser reduzido abaixo da ocupação atual: férias já aprovadas não são desfeitas.
- Usuários não são excluídos, são desativados (histórico preservado). Não é possível: desativar/rebaixar o último
  ADMIN, desativar a si mesmo, rebaixar/desativar quem é gestor de setor, ou trocar de setor com férias
  pendentes/aprovadas futuras.
- A solicitação guarda o `setor_id` do momento do pedido.
- Gestor ↔ setor é `ManyToOne`: um gestor já pode gerir vários setores.

## Testes

```bash
./mvnw test            # unitários (sem Docker) + ITs (ignorados se não houver Docker)
```
`AprovacaoConcorrenteIT` sobe um PostgreSQL via Testcontainers e dispara aprovações simultâneas para provar que o
limite nunca é excedido; também valida Flyway + `ddl-auto=validate`.
