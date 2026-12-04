<#
.SYNOPSIS
    Prueba de humo (end-to-end) de los 4 microservicios contenerizados:
    auth-service (8101), driver-service (8102), order-service (8103) y attachment-service (8104).

.DESCRIPTION
    1. (Opcional, -Up) compila los jar y levanta el docker-compose.yml de la raiz
       (4 bases de datos + 4 servicios, en orden de dependencias).
    2. Espera a que /actuator/health de cada servicio responda 200.
    3. Recorre el flujo completo: registro/login -> conductor -> orden -> asignacion -> cambio de estado
       -> subida, listado y descarga de un adjunto, incluyendo casos de error (401, 400, 404, 409...).
    4. Imprime un resumen y sale con codigo 1 si alguna prueba falla.

    Usa curl.exe (incluido en Windows 10/11). Compatible con Windows PowerShell 5.1 y PowerShell 7.

.EXAMPLE
    .\test-microservices.ps1            # solo prueba (los contenedores ya estan arriba)
    .\test-microservices.ps1 -Up        # compila, levanta todo y prueba
    .\test-microservices.ps1 -Up -Down  # igual, y al final baja los contenedores
#>
[CmdletBinding()]
param(
    [switch]$Up,                       # compilar + docker compose up -d --build
    [switch]$Down,                     # docker compose down al terminar
    [switch]$SkipBuild,                # con -Up, no ejecutar mvnw package
    [int]$HealthTimeoutSec = 180,
    [string]$AuthUrl       = "http://localhost:8101",
    [string]$DriverUrl     = "http://localhost:8102",
    [string]$OrderUrl      = "http://localhost:8103",
    [string]$AttachmentUrl = "http://localhost:8104"
)

$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot
$Tmp  = Join-Path ([IO.Path]::GetTempPath()) ("ms-test-" + [guid]::NewGuid().ToString("N").Substring(0, 8))
New-Item -ItemType Directory -Path $Tmp | Out-Null

if (-not (Get-Command curl.exe -ErrorAction SilentlyContinue)) {
    Write-Host "No se encontro curl.exe en el PATH." -ForegroundColor Red
    exit 2
}

# Orden de arranque: order necesita driver (8102) y attachment necesita order (8103) en el host.
$Services = @(
    @{ Name = "driver-service";     Url = $DriverUrl;     JarInTarget = $true  },
    @{ Name = "order-service";      Url = $OrderUrl;      JarInTarget = $true  },
    @{ Name = "auth-service";       Url = $AuthUrl;       JarInTarget = $false },  # compila dentro del Dockerfile
    @{ Name = "attachment-service"; Url = $AttachmentUrl; JarInTarget = $true  }
)

# ------------------------------------------------------------------ utilidades

$script:Passed = 0
$script:Failed = 0
$script:Failures = New-Object System.Collections.Generic.List[string]

function Write-Section([string]$Title) {
    Write-Host ""
    Write-Host ("=== " + $Title + " ") -ForegroundColor Cyan
}

function Assert-True([bool]$Condition, [string]$Name, [string]$Detail = "") {
    if ($Condition) {
        $script:Passed++
        Write-Host ("  [OK]   " + $Name) -ForegroundColor Green
    } else {
        $script:Failed++
        $script:Failures.Add($Name)
        Write-Host ("  [FAIL] " + $Name) -ForegroundColor Red
        if ($Detail) { Write-Host ("         " + $Detail) -ForegroundColor DarkGray }
    }
}

# Ejecuta una peticion HTTP con curl.exe y devuelve @{ Status; Body; Json }.
function Invoke-Api {
    param(
        [string]$Method = "GET",
        [string]$Url,
        $Body = $null,              # objeto -> se serializa a JSON
        [string]$Token = $null,
        [string[]]$Form = $null,    # partes multipart, p. ej. "kind=IMAGE", "file=@C:\x.png;type=image/png"
        [string]$OutFile = $null    # guardar el cuerpo (binario) en este archivo
    )
    $respFile = if ($OutFile) { $OutFile } else { Join-Path $Tmp "resp.bin" }
    if (Test-Path $respFile) { Remove-Item $respFile -Force }

    $curlArgs = @("-s", "-S", "--max-time", "30", "-o", $respFile, "-w", "%{http_code}", "-X", $Method)
    if ($Token) { $curlArgs += @("-H", "Authorization: Bearer $Token") }
    if ($null -ne $Body) {
        $bodyFile = Join-Path $Tmp "req.json"
        # UTF-8 sin BOM (Out-File de PS 5.1 anadiria BOM y Jackson lo rechaza).
        [IO.File]::WriteAllText($bodyFile, ($Body | ConvertTo-Json -Depth 10 -Compress), (New-Object Text.UTF8Encoding $false))
        $curlArgs += @("-H", "Content-Type: application/json", "--data-binary", "@$bodyFile")
    }
    if ($Form) { foreach ($f in $Form) { $curlArgs += @("-F", $f) } }
    $curlArgs += $Url

    # En PS 5.1, con ErrorActionPreference=Stop, cualquier linea en stderr de curl (p. ej. conexion
    # rechazada mientras el servicio arranca) se convertiria en excepcion: aqui solo interesa el codigo.
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try { $status = & curl.exe @curlArgs 2>$null } finally { $ErrorActionPreference = $prevEap }
    $code = 0
    [void][int]::TryParse(($status | Out-String).Trim(), [ref]$code)

    $text = ""
    $json = $null
    if (-not $OutFile -and (Test-Path $respFile)) {
        $text = [IO.File]::ReadAllText($respFile, [Text.Encoding]::UTF8)
        if ($text) { try { $json = $text | ConvertFrom-Json } catch { } }
    }
    return [pscustomobject]@{ Status = $code; Body = $text; Json = $json }
}

function Short([string]$s) { if ($s.Length -gt 300) { $s.Substring(0, 300) + "..." } else { $s } }

function Assert-Status($Resp, [int[]]$Expected, [string]$Name) {
    Assert-True ($Expected -contains $Resp.Status) $Name ("HTTP " + $Resp.Status + " (esperado " + ($Expected -join "/") + ") " + (Short $Resp.Body))
}

# ------------------------------------------------------------------ 0. levantar (opcional)

# docker y mvnw escriben su progreso en stderr; en PS 5.1 eso no debe tratarse como error
# (el fallo real se detecta con $LASTEXITCODE).
function Invoke-Native([scriptblock]$Cmd) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try { & $Cmd 2>&1 | ForEach-Object { Write-Host ("    " + $_) -ForegroundColor DarkGray } }
    finally { $ErrorActionPreference = $prev }
}

if ($Up) {
    Write-Section "Levantando contenedores"
    if (-not (Test-Path (Join-Path $Root ".env"))) {
        Write-Host "Falta .env en la raiz (copia .env.example y rellenalo)." -ForegroundColor Red
        exit 2
    }
    if (-not $SkipBuild) {
        foreach ($svc in $Services | Where-Object { $_.JarInTarget }) {
            Push-Location (Join-Path $Root $svc.Name)
            try {
                Write-Host ("> " + $svc.Name + ": mvnw package -DskipTests")
                Invoke-Native { & .\mvnw.cmd -q -B package -DskipTests }
                if ($LASTEXITCODE -ne 0) { throw ("Fallo la compilacion de " + $svc.Name) }
            } finally { Pop-Location }
        }
    }
    # docker-compose.yml de la raiz: levanta las 4 bases y los 4 servicios en orden de dependencias.
    Push-Location $Root
    try {
        Write-Host "> docker compose up -d --build"
        Invoke-Native { & docker compose up -d --build }
        if ($LASTEXITCODE -ne 0) { throw "Fallo docker compose up" }
    } finally { Pop-Location }
}

# ------------------------------------------------------------------ 1. health

Write-Section "Health checks"
foreach ($svc in $Services) {
    $deadline = (Get-Date).AddSeconds($HealthTimeoutSec)
    $r = $null
    do {
        $r = Invoke-Api -Url ($svc.Url + "/actuator/health")
        if ($r.Status -eq 200) { break }
        Start-Sleep -Seconds 3
    } while ((Get-Date) -lt $deadline)
    $isUp = ($r.Status -eq 200) -and ($r.Json.status -eq "UP")
    Assert-True $isUp ($svc.Name + " /actuator/health = UP") ("HTTP " + $r.Status + " " + (Short $r.Body))
}

if ($script:Failed -gt 0) {
    Write-Host ""
    Write-Host "Hay servicios caidos; se cancelan las pruebas funcionales." -ForegroundColor Red
    Write-Host "Revisa: docker ps -a   y   docker compose logs (en la carpeta del servicio)." -ForegroundColor Yellow
    Remove-Item $Tmp -Recurse -Force -ErrorAction SilentlyContinue
    exit 1
}

$suffix = [guid]::NewGuid().ToString("N").Substring(0, 8)
$fakeId = [guid]::NewGuid().ToString()

# ------------------------------------------------------------------ 2. auth-service

Write-Section "auth-service"
$email = "smoke-$suffix@example.com"
$password = "S3cure-Passw0rd"

$r = Invoke-Api -Method POST -Url "$AuthUrl/api/v1/auth/register" -Body @{ email = $email; password = $password }
Assert-Status $r 201 "POST /register crea usuario (201)"

$r = Invoke-Api -Method POST -Url "$AuthUrl/api/v1/auth/register" -Body @{ email = $email; password = $password }
Assert-Status $r 409 "POST /register con email repetido (409)"

$r = Invoke-Api -Method POST -Url "$AuthUrl/api/v1/auth/register" -Body @{ email = "no-es-email"; password = "123" }
Assert-Status $r 400 "POST /register con datos invalidos (400)"

$r = Invoke-Api -Method POST -Url "$AuthUrl/api/v1/auth/login" -Body @{ email = $email; password = "incorrecta" }
Assert-Status $r 401 "POST /login con password incorrecta (401)"

$r = Invoke-Api -Method POST -Url "$AuthUrl/api/v1/auth/login" -Body @{ email = $email; password = $password }
Assert-Status $r 200 "POST /login (200)"
$token = $r.Json.accessToken
Assert-True ([bool]$token) "POST /login devuelve accessToken"

if (-not $token) {
    Write-Host "Sin token no se pueden probar el resto de servicios." -ForegroundColor Red
    Remove-Item $Tmp -Recurse -Force -ErrorAction SilentlyContinue
    exit 1
}

$r = Invoke-Api -Url "$AuthUrl/api/v1/auth/me" -Token $token
Assert-Status $r 200 "GET /me con token (200)"
Assert-True ($r.Json.email -eq $email) "GET /me devuelve el email del usuario" (Short $r.Body)

$r = Invoke-Api -Url "$AuthUrl/api/v1/auth/me"
Assert-Status $r 401 "GET /me sin token (401)"

# ------------------------------------------------------------------ 3. driver-service

Write-Section "driver-service"
$r = Invoke-Api -Url "$DriverUrl/api/v1/drivers"
Assert-Status $r 401 "GET /drivers sin token (401)"

$r = Invoke-Api -Url "$DriverUrl/api/v1/drivers" -Token "token.invalido.xyz"
Assert-Status $r 401 "GET /drivers con token invalido (401)"

$license = "LIC-" + $suffix.ToUpper()
$r = Invoke-Api -Method POST -Url "$DriverUrl/api/v1/drivers" -Token $token -Body @{ name = "Conductor Smoke $suffix"; licenseNumber = $license }
Assert-Status $r 201 "POST /drivers crea conductor (201)"
$driverId = $r.Json.id
Assert-True ($r.Json.active -eq $true) "Conductor nuevo activo por defecto" (Short $r.Body)

$r = Invoke-Api -Method POST -Url "$DriverUrl/api/v1/drivers" -Token $token -Body @{ name = "Duplicado"; licenseNumber = $license }
Assert-Status $r 409 "POST /drivers con licencia repetida (409)"

$r = Invoke-Api -Method POST -Url "$DriverUrl/api/v1/drivers" -Token $token -Body @{ name = ""; licenseNumber = "x" }
Assert-Status $r 400 "POST /drivers con datos invalidos (400)"

$r = Invoke-Api -Url "$DriverUrl/api/v1/drivers/$driverId" -Token $token
Assert-Status $r 200 "GET /drivers/{id} (200)"

$r = Invoke-Api -Url "$DriverUrl/api/v1/drivers/$fakeId" -Token $token
Assert-Status $r 404 "GET /drivers/{id} inexistente (404)"

$r = Invoke-Api -Url "$DriverUrl/api/v1/drivers?page=0&size=5" -Token $token
Assert-Status $r 200 "GET /drivers paginado (200)"
Assert-True ($null -ne $r.Json.content) "GET /drivers devuelve 'content'" (Short $r.Body)

$r = Invoke-Api -Method PATCH -Url "$DriverUrl/api/v1/drivers/$driverId" -Token $token -Body @{ name = "Conductor Smoke $suffix (editado)" }
Assert-Status $r 200 "PATCH /drivers/{id} (200)"

$r = Invoke-Api -Method PATCH -Url "$DriverUrl/api/v1/drivers/$driverId" -Token $token -Body @{}
Assert-Status $r 400 "PATCH /drivers/{id} sin campos (400)"

# ------------------------------------------------------------------ 4. order-service (+ llamada a driver-service)

Write-Section "order-service"
$r = Invoke-Api -Method POST -Url "$OrderUrl/api/v1/orders" -Body @{ origin = "A"; destination = "B" }
Assert-Status $r 401 "POST /orders sin token (401)"

$r = Invoke-Api -Method POST -Url "$OrderUrl/api/v1/orders" -Token $token -Body @{ origin = "Av. Reforma 222, CDMX"; destination = "Blvd. 5 de Mayo 10, Puebla" }
Assert-Status $r 201 "POST /orders crea orden (201)"
$orderId = $r.Json.id
Assert-True ($r.Json.status -eq "CREATED") "Orden nueva en estado CREATED" (Short $r.Body)

$r = Invoke-Api -Method POST -Url "$OrderUrl/api/v1/orders" -Token $token -Body @{ origin = ""; destination = "" }
Assert-Status $r 400 "POST /orders con datos invalidos (400)"

$r = Invoke-Api -Url "$OrderUrl/api/v1/orders/$orderId" -Token $token
Assert-Status $r 200 "GET /orders/{id} (200)"

$r = Invoke-Api -Url "$OrderUrl/api/v1/orders/$fakeId" -Token $token
Assert-Status $r 404 "GET /orders/{id} inexistente (404)"

$r = Invoke-Api -Url "$OrderUrl/api/v1/orders?status=CREATED&size=5" -Token $token
Assert-Status $r 200 "GET /orders?status=CREATED (200)"

$r = Invoke-Api -Method POST -Url "$OrderUrl/api/v1/orders/$orderId/assign" -Token $token -Body @{ driverId = $driverId }
Assert-Status $r 200 "POST /orders/{id}/assign (order -> driver-service) (200)"
Assert-True ($r.Json.driverId -eq $driverId) "La orden queda con el driverId asignado" (Short $r.Body)
Assert-True ([bool]$r.Json.driverName) "La orden trae driverName (vino de driver-service)" (Short $r.Body)

$r = Invoke-Api -Method POST -Url "$OrderUrl/api/v1/orders/$orderId/assign" -Token $token -Body @{ driverId = $fakeId }
Assert-Status $r @(404, 409, 422) "POST /orders/{id}/assign con conductor inexistente (4xx)"

$r = Invoke-Api -Method PATCH -Url "$OrderUrl/api/v1/orders/$orderId/status" -Token $token -Body @{ status = "IN_TRANSIT" }
Assert-Status $r 200 "PATCH /orders/{id}/status CREATED -> IN_TRANSIT (200)"

$r = Invoke-Api -Method PATCH -Url "$OrderUrl/api/v1/orders/$orderId/status" -Token $token -Body @{ status = "CREATED" }
Assert-Status $r @(409, 422) "PATCH /orders/{id}/status transicion invalida IN_TRANSIT -> CREATED (409/422)"

# ------------------------------------------------------------------ 5. attachment-service (+ llamada a order-service)

Write-Section "attachment-service"
# PNG valido de 1x1 px.
$pngPath = Join-Path $Tmp "smoke.png"
[IO.File]::WriteAllBytes($pngPath, [Convert]::FromBase64String(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFBQIAX8jx0gAAAABJRU5ErkJggg=="))
$txtPath = Join-Path $Tmp "smoke.txt"
[IO.File]::WriteAllText($txtPath, "no soy una imagen")

$attachUrl = "$AttachmentUrl/api/v1/orders/$orderId/attachments"

$r = Invoke-Api -Url $attachUrl
Assert-Status $r 401 "GET attachments sin token (401)"

$r = Invoke-Api -Method POST -Url $attachUrl -Token $token -Form @("kind=IMAGE", "file=@$pngPath;type=image/png")
Assert-Status $r 201 "POST attachments sube PNG (attachment -> order-service) (201)"
$attachmentId = $r.Json.id

$r = Invoke-Api -Method POST -Url $attachUrl -Token $token -Form @("kind=IMAGE", "file=@$txtPath;type=text/plain")
Assert-Status $r 400 "POST attachments con tipo no permitido (400)"

$r = Invoke-Api -Method POST -Url $attachUrl -Token $token -Form @("kind=DOCUMENT", "file=@$pngPath;type=image/png")
Assert-Status $r 400 "POST attachments PNG como DOCUMENT (400)"

$r = Invoke-Api -Method POST -Url "$AttachmentUrl/api/v1/orders/$fakeId/attachments" -Token $token -Form @("kind=IMAGE", "file=@$pngPath;type=image/png")
Assert-Status $r 404 "POST attachments a orden inexistente (404)"

$r = Invoke-Api -Url $attachUrl -Token $token
Assert-Status $r 200 "GET attachments lista (200)"
$found = @($r.Json | Where-Object { $_.id -eq $attachmentId }).Count -eq 1
Assert-True $found "El adjunto subido aparece en el listado" (Short $r.Body)

$downloaded = Join-Path $Tmp "downloaded.png"
$r = Invoke-Api -Url "$attachUrl/$attachmentId/download" -Token $token -OutFile $downloaded
Assert-Status $r 200 "GET attachments/{id}/download (200)"
$same = (Test-Path $downloaded) -and ((Get-FileHash $downloaded).Hash -eq (Get-FileHash $pngPath).Hash)
Assert-True $same "El archivo descargado es identico al subido"

$r = Invoke-Api -Url "$attachUrl/$fakeId/download" -Token $token
Assert-Status $r 404 "GET download de adjunto inexistente (404)"

# ------------------------------------------------------------------ resumen

Remove-Item $Tmp -Recurse -Force -ErrorAction SilentlyContinue

if ($Down) {
    Write-Section "Bajando contenedores"
    Push-Location $Root
    try { Invoke-Native { & docker compose down } } finally { Pop-Location }
}

Write-Host ""
Write-Host "==========================================" -ForegroundColor Cyan
$total = $script:Passed + $script:Failed
Write-Host ("Pruebas: $total   OK: " + $script:Passed + "   FAIL: " + $script:Failed)
if ($script:Failed -gt 0) {
    Write-Host "Fallaron:" -ForegroundColor Red
    foreach ($f in $script:Failures) { Write-Host ("  - " + $f) -ForegroundColor Red }
    exit 1
}
Write-Host "Todos los microservicios responden correctamente." -ForegroundColor Green
exit 0
