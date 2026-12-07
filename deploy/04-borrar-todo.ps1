# Paso final (opcional): borra la API y el User Pool para no dejar recursos en AWS
# Uso:  .\deploy\04-borrar-todo.ps1
param(
    [string]$StackName = "users-api"
)

$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$configPath = Join-Path $here "config.json"

function Invoke-Native {
    # Ejecuta un comando externo (aws, sam) y falla si devuelve codigo distinto de 0
    $exe = $args[0]
    $rest = @()
    if ($args.Count -gt 1) { $rest = $args[1..($args.Count - 1)] }
    $out = & $exe @rest
    if ($LASTEXITCODE -ne 0) { throw "Fallo: $exe $($rest -join ' ') (codigo $LASTEXITCODE)" }
    return $out
}

function Invoke-Live {
    # Igual que Invoke-Native pero muestra la salida en vivo (para comandos largos como sam)
    $exe = $args[0]
    $rest = @()
    if ($args.Count -gt 1) { $rest = $args[1..($args.Count - 1)] }
    & $exe @rest | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "Fallo: $exe $($rest -join ' ') (codigo $LASTEXITCODE)" }
}

function Read-Config {
    if (-not (Test-Path $configPath)) { throw "No existe $configPath. Ejecuta primero 01-crear-cognito.ps1" }
    return Get-Content $configPath -Raw | ConvertFrom-Json
}

function Save-Config($cfg) {
    $cfg | ConvertTo-Json | Set-Content -Path $configPath -Encoding ascii
}

$cfg = Read-Config
Write-Host "Se borrara el stack '$StackName' y el User Pool $($cfg.UserPoolId) en $($cfg.Region)." -ForegroundColor Yellow
$ok = Read-Host "Escribe SI para continuar"
if ($ok -ne "SI") { Write-Host "Cancelado."; exit 0 }

Invoke-Live sam delete --stack-name $StackName --region $cfg.Region --no-prompts
Invoke-Native aws cognito-idp delete-user-pool --region $cfg.Region --user-pool-id $cfg.UserPoolId
Remove-Item $configPath
Write-Host "Recursos borrados." -ForegroundColor Green
