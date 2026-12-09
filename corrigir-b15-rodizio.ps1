$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$utf8NoBom = [System.Text.UTF8Encoding]::new($false)

if (Test-Path (Join-Path (Get-Location) "pom.xml")) {
    $root = (Get-Location).Path
} elseif (Test-Path (Join-Path $env:USERPROFILE "Downloads\feriaflow-backend\feriaflow\pom.xml")) {
    $root = Join-Path $env:USERPROFILE "Downloads\feriaflow-backend\feriaflow"
} else {
    Write-Error "Arquivo pom.xml nao encontrado."
    exit 1
}

$T = Join-Path $root "src\test\java\api\system\feriaflow"

# 1. Corrigir FeriadosNacionaisCalculator.doAno(...) em EscalaRodizioIT.java
$itPath = Join-Path $T "EscalaRodizioIT.java"
$itTxt = ([System.IO.File]::ReadAllText($itPath, $utf8NoBom)) -replace "`r`n", "`n"
$itTxt = $itTxt.Replace(
    "import api.system.feriaflow.service.FeriadosNacionaisCalculator;",
    "import api.system.feriaflow.service.FeriadosNacionaisCalculator;`nimport api.system.feriaflow.service.FeriadosNacionaisCalculator.FeriadoNacional;"
)
$itTxt = $itTxt.Replace(
    "feriados.addAll(FeriadosNacionaisCalculator.doAno(d.getYear()));",
    "feriados.addAll(FeriadosNacionaisCalculator.doAno(d.getYear()).stream().map(FeriadoNacional::data).toList());"
)
$itTxt = $itTxt.Replace(
    "feriados.addAll(FeriadosNacionaisCalculator.doAno(d.getYear() + 1));",
    "feriados.addAll(FeriadosNacionaisCalculator.doAno(d.getYear() + 1).stream().map(FeriadoNacional::data).toList());"
)
[System.IO.File]::WriteAllText($itPath, $itTxt, $utf8NoBom)
Write-Host "[CORRIGIDO] EscalaRodizioIT.java (FeriadoNacional::data)" -ForegroundColor Green

# 2. Corrigir construtor de UsuarioPrincipal em EscalaRodizioServiceTest.java
$unitPath = Join-Path $T "service\EscalaRodizioServiceTest.java"
$unitTxt = ([System.IO.File]::ReadAllText($unitPath, $utf8NoBom)) -replace "`r`n", "`n"
$unitTxt = $unitTxt.Replace(
    'gestorPrincipal = new UsuarioPrincipal(1L, "o@feriaflow.local", Perfil.GESTOR);',
    'gestorPrincipal = new UsuarioPrincipal(1L, "O", "o@feriaflow.local", "hash", Perfil.GESTOR, SETOR_ID, true);'
)
[System.IO.File]::WriteAllText($unitPath, $unitTxt, $utf8NoBom)
Write-Host "[CORRIGIDO] EscalaRodizioServiceTest.java (UsuarioPrincipal 7 args)" -ForegroundColor Green

# 3. Remover script temporario anterior do B15
$prevScript = Join-Path $root "aplicar-bloco-b15-rodizio-seed-testes.ps1"
if (Test-Path $prevScript) {
    Remove-Item -LiteralPath $prevScript -Force
}

# 4. Executar suite completa Maven (mvnw -B verify)
Write-Host "`n=== Executando suite completa Maven (mvnw -B verify) ===" -ForegroundColor Cyan
Push-Location $root
try {
    & .\mvnw.cmd -B verify
    if ($LASTEXITCODE -eq 0) {
        Write-Host "`n[SUCESSO] Bloco B15 concluido! Todos os testes unitarios e de integracao passaram!" -ForegroundColor Green
    } else {
        Write-Warning "mvnw -B verify retornou codigo $LASTEXITCODE. Verifique o log acima."
        exit $LASTEXITCODE
    }
} finally {
    Pop-Location
}