<#
.SYNOPSIS
    FeriaFlow - configura a conexão Front-end <-> Back-end (Windows / PowerShell).

.DESCRIPTION
    1) Gera/atualiza o .env do back-end (segredo JWT, CORS, admin inicial, URLs)
    2) Gera o .env.local do front-end (VITE_API_URL)
    3) Testa se a API responde e se o CORS libera a origem do front

    É idempotente: rodar de novo só atualiza URLs/CORS e preserva os segredos.

.EXAMPLE
    .\scripts\configurar-ambiente.ps1
    .\scripts\configurar-ambiente.ps1 -FrontendUrl https://rh.empresa.com.br -ApiUrl https://api.empresa.com.br
    .\scripts\configurar-ambiente.ps1 -AplicarNaSessao     # carrega o .env nesta janela do PowerShell
    .\scripts\configurar-ambiente.ps1 -Force               # regenera TUDO (invalida os tokens atuais)
#>
[CmdletBinding()]
param(
    [string]$ApiUrl        = 'http://localhost:8080',
    [string]$FrontendUrl   = 'http://localhost:5173',
    [string]$AdminEmail    = 'admin@feriaflow.local',
    [string]$AdminSenha    = '',
    [string]$FrontendDir   = '',
    [switch]$Force,
    [switch]$AplicarNaSessao
)

$ErrorActionPreference = 'Stop'

$Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
if ([string]::IsNullOrWhiteSpace($FrontendDir)) { $FrontendDir = Join-Path $Root '..\feriaflow-frontend' }
$ApiUrl      = $ApiUrl.TrimEnd('/')
$FrontendUrl = $FrontendUrl.TrimEnd('/')
$EnvFile     = Join-Path $Root '.env'
$Utf8SemBom  = New-Object System.Text.UTF8Encoding($false)   # BOM quebraria a leitura do docker compose

function Ok($m)   { Write-Host "  [OK] $m" -ForegroundColor Green }
function Warn($m) { Write-Host "  [!]  $m" -ForegroundColor Yellow }
function Info($m) { Write-Host $m -ForegroundColor Cyan }

# Aleatoriedade criptograficamente segura -> string hexadecimal
function New-Hex([int]$bytes) {
    $b = New-Object byte[] $bytes
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($b) } finally { $rng.Dispose() }
    -join ($b | ForEach-Object { $_.ToString('x2') })
}

function Read-EnvLines { if (Test-Path $EnvFile) { [System.IO.File]::ReadAllLines($EnvFile) } else { @() } }
function Has-Key([string]$key) { [bool](Read-EnvLines | Where-Object { $_ -match "^$([regex]::Escape($key))=.+" }) }

# Substitui a linha KEY=... ou acrescenta ao final
function Set-EnvKey([string]$key, [string]$value) {
    $lines = @(Read-EnvLines)
    $found = $false
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match "^$([regex]::Escape($key))=") { $lines[$i] = "$key=$value"; $found = $true }
    }
    if (-not $found) { $lines += "$key=$value" }
    [System.IO.File]::WriteAllLines($EnvFile, [string[]]$lines, $Utf8SemBom)
}

# ---------------------------------------------------------------- 1) Back-end
Info "1/3  Back-end  ($EnvFile)"
$senhaGerada = ''
if ($Force -or -not (Test-Path $EnvFile)) {
    if (Test-Path $EnvFile) { Warn '-Force: o .env anterior será substituído (os tokens JWT atuais deixarão de valer)' }
    if ([string]::IsNullOrEmpty($AdminSenha)) { $AdminSenha = "Adm@$(New-Hex 10)Z9"; $senhaGerada = $AdminSenha }
    $conteudo = @(
        '# Gerado por scripts/configurar-ambiente.ps1 - NÃO versionar (está no .gitignore)',
        "JWT_SECRET=$(New-Hex 32)",
        "BOOTSTRAP_ADMIN_EMAIL=$AdminEmail",
        "BOOTSTRAP_ADMIN_SENHA=$AdminSenha"
    )
    [System.IO.File]::WriteAllLines($EnvFile, [string[]]$conteudo, $Utf8SemBom)
    Ok '.env criado com segredo JWT de 256 bits'
} else {
    if (-not (Has-Key 'JWT_SECRET')) { Set-EnvKey 'JWT_SECRET' (New-Hex 32); Ok 'JWT_SECRET ausente: gerado' }
    if (-not [string]::IsNullOrEmpty($AdminSenha)) { Set-EnvKey 'BOOTSTRAP_ADMIN_SENHA' $AdminSenha }
    if (-not (Has-Key 'BOOTSTRAP_ADMIN_EMAIL')) { Set-EnvKey 'BOOTSTRAP_ADMIN_EMAIL' $AdminEmail }
    if (-not (Has-Key 'BOOTSTRAP_ADMIN_SENHA')) { $senhaGerada = "Adm@$(New-Hex 10)Z9"; Set-EnvKey 'BOOTSTRAP_ADMIN_SENHA' $senhaGerada }
    Ok '.env existente preservado (segredos mantidos)'
}
Set-EnvKey 'CORS_ALLOWED_ORIGINS' $FrontendUrl
Set-EnvKey 'FRONTEND_URL' $FrontendUrl
Ok "CORS liberado para a origem  $FrontendUrl"
Ok "FRONTEND_URL (links dos e-mails)  $FrontendUrl"

# ---------------------------------------------------------------- 2) Front-end
Info '2/3  Front-end'
if (Test-Path $FrontendDir) {
    $frontEnv = Join-Path (Resolve-Path $FrontendDir).Path '.env.local'
    [System.IO.File]::WriteAllLines($frontEnv, [string[]]@('# Gerado por scripts/configurar-ambiente.ps1', "VITE_API_URL=$ApiUrl"), $Utf8SemBom)
    Ok "$frontEnv  ->  VITE_API_URL=$ApiUrl"
} else {
    Warn "Pasta do front não encontrada: $FrontendDir"
    Warn "Crie o arquivo .env.local do front com:  VITE_API_URL=$ApiUrl   (ou use -FrontendDir)"
}

# ---------------------------------------------------------------- 3) Teste de conexão
Info "3/3  Teste de conexão  ($ApiUrl)"
$apiNoAr = $false
try {
    $r = Invoke-WebRequest -Uri "$ApiUrl/api/auth/config" -UseBasicParsing -TimeoutSec 4
    $apiNoAr = ($r.StatusCode -eq 200)
} catch { $apiNoAr = $false }

if (-not $apiNoAr) {
    Warn 'API não respondeu. Normal se o back-end ainda não está rodando.'
    Warn 'Depois de subir o back-end, rode este script de novo para validar o CORS.'
} else {
    Ok "API respondendo em $ApiUrl"
    try {
        $headers = @{
            'Origin'                         = $FrontendUrl
            'Access-Control-Request-Method'  = 'GET'
            'Access-Control-Request-Headers' = 'authorization'
        }
        $pre = Invoke-WebRequest -Uri "$ApiUrl/api/auth/me" -Method Options -Headers $headers -UseBasicParsing -TimeoutSec 4
        $permitida = $pre.Headers['Access-Control-Allow-Origin']
        if ($permitida -and ($permitida -contains $FrontendUrl)) { Ok "CORS OK: a API aceita a origem $FrontendUrl" }
        else { Warn "CORS NÃO libera $FrontendUrl. Reinicie o back-end carregando o .env (veja abaixo)." }
    } catch {
        Warn "CORS NÃO libera $FrontendUrl (preflight recusado). Reinicie o back-end carregando o .env."
    }
}

# ---------------------------------------------------------------- opcional: carregar o .env na sessão
if ($AplicarNaSessao) {
    foreach ($linha in Read-EnvLines) {
        if ($linha -match '^\s*#' -or $linha -notmatch '=') { continue }
        $k, $v = $linha.Split('=', 2)
        [System.Environment]::SetEnvironmentVariable($k.Trim(), $v, 'Process')
    }
    Ok '.env carregado nas variáveis de ambiente desta sessão do PowerShell'
}

Write-Host ''
Info 'Próximos passos'
Write-Host '  Docker (lê o .env sozinho):   docker compose up --build'
Write-Host '  Local (Maven):                .\scripts\configurar-ambiente.ps1 -AplicarNaSessao ; .\mvnw.cmd spring-boot:run'
Write-Host "  Front-end:                    cd `"$FrontendDir`" ; npm install ; npm run dev"
if ($senhaGerada) {
    $emailAdmin = (Read-EnvLines | Where-Object { $_ -like 'BOOTSTRAP_ADMIN_EMAIL=*' } | Select-Object -First 1).Split('=', 2)[1]
    Write-Host ''
    Info 'Primeiro acesso (anote: a senha só aparece agora)'
    Write-Host "  e-mail: $emailAdmin"
    Write-Host "  senha:  $senhaGerada"
}