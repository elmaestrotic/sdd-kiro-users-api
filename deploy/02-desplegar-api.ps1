# Paso 2: compila y despliega la API con SAM usando los valores de deploy/config.json
# Uso:  .\deploy\02-desplegar-api.ps1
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
$apiDir = Join-Path (Split-Path -Parent $here) "users-api"

function Deploy-Stack([string]$baseUrl) {
    $overrides = "CognitoUserPoolId=$($cfg.UserPoolId) CognitoUserPoolArn=$($cfg.UserPoolArn) CognitoUserPoolClientId=$($cfg.ClientId) CognitoIssuerUrl=$($cfg.IssuerUrl) ApiBaseUrl=$baseUrl"
    Invoke-Live sam deploy --stack-name $StackName --region $cfg.Region `
        --capabilities CAPABILITY_IAM --resolve-s3 `
        --no-confirm-changeset --no-fail-on-empty-changeset `
        --parameter-overrides $overrides
}

Push-Location $apiDir
try {
    Write-Host "sam build..." -ForegroundColor Cyan
    Invoke-Live sam build

    $base = $cfg.ApiEndpoint
    if (-not $base) { $base = "https://pendiente.invalid" }

    Write-Host "sam deploy (puede tardar varios minutos por SnapStart)..." -ForegroundColor Cyan
    Deploy-Stack $base

    $endpoint = Invoke-Native aws cloudformation describe-stacks --stack-name $StackName --region $cfg.Region `
        --query "Stacks[0].Outputs[?OutputKey=='ApiEndpoint'].OutputValue" --output text
    $endpoint = ($endpoint | Out-String).Trim()

    if ($endpoint -ne $base) {
        # Primer despliegue: ahora que conocemos la URL real, se actualiza API_BASE_URL (header Location)
        $cfg.ApiEndpoint = $endpoint
        Save-Config $cfg
        Write-Host "Actualizando ApiBaseUrl con la URL real..." -ForegroundColor Cyan
        Deploy-Stack $endpoint
    }
}
finally {
    Pop-Location
}

Write-Host ""
Write-Host "API desplegada en: $($cfg.ApiEndpoint)" -ForegroundColor Green
Write-Host "Siguiente paso: .\deploy\03-probar-api.ps1"
