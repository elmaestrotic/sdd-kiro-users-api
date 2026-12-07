# Paso 1: crea el User Pool de Cognito segun docs/cognito-prerequisites.md
# Uso:  .\deploy\01-crear-cognito.ps1            (region us-east-1)
#       .\deploy\01-crear-cognito.ps1 -Region us-east-2
param(
    [string]$Region = "us-east-1",
    [string]$PoolName = "users-api-pool"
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

if (Test-Path $configPath) {
    $old = Read-Config
    if ($old.UserPoolId) {
        Write-Host "Ya existe un User Pool registrado en deploy/config.json: $($old.UserPoolId)" -ForegroundColor Yellow
        Write-Host "No se crea otro. Si quieres empezar de cero, ejecuta 04-borrar-todo.ps1 primero."
        exit 0
    }
}

Write-Host "Cuenta de AWS en uso:" -ForegroundColor Cyan
Invoke-Native aws sts get-caller-identity --output table

# Configuracion del pool (se pasa como archivo JSON para evitar problemas de comillas en PowerShell)
$poolInput = @{
    PoolName = $PoolName
    UsernameAttributes = @("email")
    Policies = @{
        PasswordPolicy = @{
            MinimumLength = 8
            RequireUppercase = $true
            RequireLowercase = $true
            RequireNumbers = $true
            RequireSymbols = $true
            TemporaryPasswordValidityDays = 7
        }
    }
    Schema = @(
        @{ Name = "firstName"; AttributeDataType = "String"; Mutable = $true; StringAttributeConstraints = @{ MinLength = "1"; MaxLength = "100" } },
        @{ Name = "lastName";  AttributeDataType = "String"; Mutable = $true; StringAttributeConstraints = @{ MinLength = "1"; MaxLength = "100" } }
    )
    AdminCreateUserConfig = @{ AllowAdminCreateUserOnly = $true }
}
$tmp = Join-Path $env:TEMP "users-api-pool-input.json"
$poolInput | ConvertTo-Json -Depth 6 | Set-Content -Path $tmp -Encoding ascii

Write-Host "Creando User Pool '$PoolName' en $Region..." -ForegroundColor Cyan
$poolOut = Invoke-Native aws cognito-idp create-user-pool --region $Region --cli-input-json "file://$tmp" --query "UserPool.[Id,Arn]" --output text
$parts = ($poolOut -join "`t") -split "\s+"
$poolId = $parts[0]
$poolArn = $parts[1]
Remove-Item $tmp -ErrorAction SilentlyContinue

Write-Host "Creando App Client (sin secret)..." -ForegroundColor Cyan
$clientId = Invoke-Native aws cognito-idp create-user-pool-client --region $Region `
    --user-pool-id $poolId --client-name "users-api-client" --no-generate-secret `
    --explicit-auth-flows ALLOW_USER_PASSWORD_AUTH ALLOW_USER_SRP_AUTH ALLOW_REFRESH_TOKEN_AUTH `
    --read-attributes email "custom:firstName" "custom:lastName" `
    --write-attributes email "custom:firstName" "custom:lastName" `
    --query "UserPoolClient.ClientId" --output text

Write-Host "Creando grupo 'admin'..." -ForegroundColor Cyan
Invoke-Native aws cognito-idp create-group --region $Region --user-pool-id $poolId `
    --group-name admin --description "Puede modificar y borrar cualquier usuario" | Out-Null

$cfg = [ordered]@{
    Region      = $Region
    UserPoolId  = $poolId
    UserPoolArn = $poolArn
    ClientId    = ($clientId | Out-String).Trim()
    IssuerUrl   = "https://cognito-idp.$Region.amazonaws.com/$poolId"
    ApiEndpoint = ""
}
Save-Config $cfg

Write-Host ""
Write-Host "Listo. Valores guardados en deploy/config.json:" -ForegroundColor Green
$cfg | Format-List
Write-Host "Siguiente paso: .\deploy\02-desplegar-api.ps1"
