#!/usr/bin/env bash
# =============================================================================
# FeriaFlow - configura a conexão Front-end <-> Back-end
#
#   1) Gera/atualiza o .env do back-end (segredo JWT, CORS, admin inicial, URLs)
#   2) Gera o .env.local do front-end (VITE_API_URL)
#   3) Testa se a API responde e se o CORS libera a origem do front
#
# Uso:
#   ./scripts/configurar-ambiente.sh [opções]
#     --api-url URL         URL da API            (padrão: http://localhost:8080)
#     --frontend-url URL    origem do front       (padrão: http://localhost:5173)
#     --admin-email EMAIL   e-mail do 1º ADMIN    (padrão: admin@feriaflow.local)
#     --admin-senha SENHA   senha do 1º ADMIN     (padrão: gera uma senha forte)
#     --frontend-dir DIR    pasta do front        (padrão: ../feriaflow-frontend)
#     --force               regenera TODO o .env (inclusive o segredo JWT)
#
# É idempotente: rodar de novo só atualiza URLs/CORS e preserva os segredos.
# =============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
API_URL="http://localhost:8080"
FRONT_URL="http://localhost:5173"
ADMIN_EMAIL="admin@feriaflow.local"
ADMIN_SENHA=""
FRONT_DIR="$ROOT/../feriaflow-frontend"
FORCE=0

while [ $# -gt 0 ]; do
  case "$1" in
    --api-url)       API_URL="${2:?valor ausente}"; shift 2 ;;
    --frontend-url)  FRONT_URL="${2:?valor ausente}"; shift 2 ;;
    --admin-email)   ADMIN_EMAIL="${2:?valor ausente}"; shift 2 ;;
    --admin-senha)   ADMIN_SENHA="${2:?valor ausente}"; shift 2 ;;
    --frontend-dir)  FRONT_DIR="${2:?valor ausente}"; shift 2 ;;
    --force)         FORCE=1; shift ;;
    -h|--help)       sed -n '2,22p' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) echo "Opção desconhecida: $1 (use --help)" >&2; exit 2 ;;
  esac
done

API_URL="${API_URL%/}"
FRONT_URL="${FRONT_URL%/}"
ENV_FILE="$ROOT/.env"

ok()   { printf '  \033[32m✔\033[0m %s\n' "$1"; }
warn() { printf '  \033[33m!\033[0m %s\n' "$1"; }
info() { printf '\033[1m%s\033[0m\n' "$1"; }

# Aleatoriedade segura sem depender de openssl (od lê direto de /dev/urandom)
hex() { od -An -N"$1" -tx1 /dev/urandom | tr -d ' \n'; }

# upsert KEY VALUE no .env (substitui a linha existente ou acrescenta)
upsert() {
  local key="$1" val="$2" esc
  esc="$(printf '%s' "$val" | sed -e 's/[&|\\]/\\&/g')"
  if grep -qE "^${key}=" "$ENV_FILE" 2>/dev/null; then
    sed -i.bak -E "s|^${key}=.*|${key}=${esc}|" "$ENV_FILE" && rm -f "$ENV_FILE.bak"
  else
    printf '%s=%s\n' "$key" "$val" >> "$ENV_FILE"
  fi
}
has_key() { grep -qE "^$1=.+" "$ENV_FILE" 2>/dev/null; }

info "1/3  Back-end  ($ENV_FILE)"
SENHA_GERADA=""
if [ "$FORCE" = 1 ] || [ ! -f "$ENV_FILE" ]; then
  [ -f "$ENV_FILE" ] && warn "--force: .env anterior será substituído (os tokens JWT atuais deixarão de valer)"
  [ -n "$ADMIN_SENHA" ] || { ADMIN_SENHA="Adm@$(hex 10)Z9"; SENHA_GERADA="$ADMIN_SENHA"; }
  cat > "$ENV_FILE" <<ENV
# Gerado por scripts/configurar-ambiente.sh - NÃO versionar (está no .gitignore)
JWT_SECRET=$(hex 32)
BOOTSTRAP_ADMIN_EMAIL=$ADMIN_EMAIL
BOOTSTRAP_ADMIN_SENHA=$ADMIN_SENHA
ENV
  ok ".env criado com segredo JWT de 256 bits"
else
  has_key JWT_SECRET || { upsert JWT_SECRET "$(hex 32)"; ok "JWT_SECRET ausente: gerado"; }
  [ -n "$ADMIN_SENHA" ] && upsert BOOTSTRAP_ADMIN_SENHA "$ADMIN_SENHA"
  has_key BOOTSTRAP_ADMIN_EMAIL || upsert BOOTSTRAP_ADMIN_EMAIL "$ADMIN_EMAIL"
  has_key BOOTSTRAP_ADMIN_SENHA || { SENHA_GERADA="Adm@$(hex 10)Z9"; upsert BOOTSTRAP_ADMIN_SENHA "$SENHA_GERADA"; }
  ok ".env existente preservado (segredos mantidos)"
fi
upsert CORS_ALLOWED_ORIGINS "$FRONT_URL"
upsert FRONTEND_URL "$FRONT_URL"
ok "CORS liberado para a origem  $FRONT_URL"
ok "FRONTEND_URL (links dos e-mails)  $FRONT_URL"

info "2/3  Front-end"
if [ -d "$FRONT_DIR" ]; then
  FRONT_ENV="$FRONT_DIR/.env.local"
  printf '# Gerado por scripts/configurar-ambiente.sh\nVITE_API_URL=%s\n' "$API_URL" > "$FRONT_ENV"
  ok "$FRONT_ENV  ->  VITE_API_URL=$API_URL"
else
  warn "Pasta do front não encontrada: $FRONT_DIR"
  warn "Crie o arquivo .env.local do front com:  VITE_API_URL=$API_URL   (ou use --frontend-dir)"
fi

info "3/3  Teste de conexão  ($API_URL)"
if ! command -v curl >/dev/null 2>&1; then
  warn "curl não encontrado: teste de conexão ignorado"
else
  CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 4 "$API_URL/api/auth/config" || true)"
  if [ "$CODE" != "200" ]; then
    warn "API não respondeu (HTTP ${CODE:-000}). Normal se o back-end ainda não está rodando."
    warn "Depois de subir o back-end, rode este script de novo para validar o CORS."
  else
    ok "API respondendo em $API_URL"
    CORS="$(curl -s -i --max-time 4 -X OPTIONS \
        -H "Origin: $FRONT_URL" -H "Access-Control-Request-Method: GET" \
        -H "Access-Control-Request-Headers: authorization" \
        "$API_URL/api/auth/me" | tr -d '\r' | grep -i '^access-control-allow-origin:' || true)"
    if printf '%s' "$CORS" | grep -qiF "$FRONT_URL"; then
      ok "CORS OK: a API aceita a origem $FRONT_URL"
    else
      warn "CORS NÃO libera $FRONT_URL. Reinicie o back-end carregando o .env (veja abaixo)."
    fi
  fi
fi

echo
info "Próximos passos"
echo "  Docker (lê o .env sozinho):   docker compose up --build"
echo "  Local (Maven):                set -a; source .env; set +a; ./mvnw spring-boot:run"
echo "  Front-end:                    cd \"$FRONT_DIR\" && npm install && npm run dev"
if [ -n "$SENHA_GERADA" ]; then
  echo
  info "Primeiro acesso (anote: a senha só aparece agora)"
  echo "  e-mail: $(grep -E '^BOOTSTRAP_ADMIN_EMAIL=' "$ENV_FILE" | cut -d= -f2-)"
  echo "  senha:  $SENHA_GERADA"
fi