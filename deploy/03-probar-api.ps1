# Paso 3: prueba la API desplegada (POST, GET, PUT, DELETE) con tokens reales de Cognito
# Uso:  .\deploy\03-probar-api.ps1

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
if (-not $cfg.ApiEndpoint) { throw "No hay ApiEndpoint en config.json. Ejecuta 02-desplegar-api.ps1" }
$api = $cfg.ApiEndpoint
$password = "SecurePass123!"
$results = New-Object System.Collections.Generic.List[object]

function Call([string]$Method, [string]$Url, $BodyObj, [string]$Token) {
    $headers = @{}
    if ($Token) { $headers["Authorization"] = "Bearer $Token" }
    $body = $null
    if ($null -ne $BodyObj) { $body = $BodyObj | ConvertTo-Json -Compress }
    try {
        $r = Invoke-WebRequest -Uri $Url -Method $Method -Headers $headers -Body $body -ContentType "application/json" -UseBasicParsing
        return [pscustomobject]@{ Status = [int]$r.StatusCode; Body = $r.Content; Headers = $r.Headers }
    } catch {
        $resp = $_.Exception.Response
        if (-not $resp) { throw }
        return [pscustomobject]@{ Status = [int]$resp.StatusCode; Body = $_.ErrorDetails.Message; Headers = @{} }
    }
}

function Check([string]$name, $r, [int]$expected) {
    $ok = ($r.Status -eq $expected)
    $results.Add([pscustomobject]@{ Prueba = $name; Esperado = $expected; Obtenido = $r.Status; Resultado = $(if ($ok) { "OK" } else { "FALLA" }) })
    $color = "Green"; if (-not $ok) { $color = "Red" }
    Write-Host ("[{0}] {1} -> {2} (esperado {3})" -f $(if ($ok) { "OK" } else { "FALLA" }), $name, $r.Status, $expected) -ForegroundColor $color
    if ($r.Body) { Write-Host "      $($r.Body)" -ForegroundColor DarkGray }
}

function Get-Token([string]$email) {
    $t = Invoke-Native aws cognito-idp initiate-auth --region $cfg.Region --client-id $cfg.ClientId `
        --auth-flow USER_PASSWORD_AUTH --auth-parameters "USERNAME=$email,PASSWORD=$password" `
        --query "AuthenticationResult.AccessToken" --output text
    return ($t | Out-String).Trim()
}

$suffix = Get-Random -Maximum 999999
$emailA = "alumno.a.$suffix@example.com"
$emailB = "alumno.b.$suffix@example.com"
Write-Host "API: $api" -ForegroundColor Cyan
Write-Host "(la primera llamada puede tardar unos segundos: arranque en frio)" -ForegroundColor DarkGray

$r = Call POST "$api/users" @{ firstName = "Ana"; lastName = "Prueba"; email = $emailA; password = $password }
Check "POST crear usuario A" $r 201
if ($r.Status -ne 201) { throw "No se pudo crear el usuario A; se detienen las pruebas." }
$idA = ($r.Body | ConvertFrom-Json).id
if ($r.Headers["Location"]) { Write-Host "      Location: $($r.Headers["Location"])" -ForegroundColor DarkGray }

Check "POST email repetido" (Call POST "$api/users" @{ firstName = "Ana"; lastName = "Prueba"; email = $emailA; password = $password }) 409
Check "POST datos invalidos" (Call POST "$api/users" @{ firstName = ""; lastName = "X"; email = "no-es-email"; password = "debil" }) 400
Check "POST sin simbolo en password" (Call POST "$api/users" @{ firstName = "Ana"; lastName = "X"; email = "x.$suffix@example.com"; password = "SecurePass123" }) 400

$r = Call POST "$api/users" @{ firstName = "Beto"; lastName = "Prueba"; email = $emailB; password = $password }
Check "POST crear usuario B" $r 201
$idB = ($r.Body | ConvertFrom-Json).id

Write-Host "Obteniendo tokens de Cognito..." -ForegroundColor Cyan
$tokenA = Get-Token $emailA
$tokenB = Get-Token $emailB

Check "GET sin token"                 (Call GET "$api/users/$idA" $null $null) 401
Check "GET con token (A ve a A)"      (Call GET "$api/users/$idA" $null $tokenA) 200
Check "GET id que no es UUID"         (Call GET "$api/users/no-es-uuid" $null $tokenA) 400
Check "PUT dueno actualiza su nombre" (Call PUT "$api/users/$idA" @{ firstName = "Anita" } $tokenA) 200
Check "DELETE de otro usuario (B a A)" (Call DELETE "$api/users/$idA" $null $tokenB) 403
Check "DELETE dueno (A se borra)"     (Call DELETE "$api/users/$idA" $null $tokenA) 204
Check "GET usuario borrado"           (Call GET "$api/users/$idA" $null $tokenB) 404
Check "DELETE limpieza (B se borra)"  (Call DELETE "$api/users/$idB" $null $tokenB) 204

Write-Host ""
$results | Format-Table -AutoSize
$fallas = @($results | Where-Object { $_.Resultado -ne "OK" }).Count
if ($fallas -eq 0) { Write-Host "Todas las pruebas pasaron." -ForegroundColor Green }
else { Write-Host "$fallas prueba(s) fallaron." -ForegroundColor Red }
