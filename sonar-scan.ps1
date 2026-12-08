<#
.SYNOPSIS
    Analiza los microservicios con SonarQube (codigo + cobertura de JaCoCo).

.DESCRIPTION
    Para cada servicio ejecuta:  mvnw verify sonar:sonar
    'verify' corre las pruebas (Testcontainers: Docker debe estar en marcha) y genera
    target/site/jacoco/jacoco.xml, que Sonar usa para la cobertura. Cada servicio aparece como un
    proyecto propio en SonarQube (pase-auth-service, pase-driver-service, ...).

    El token se lee de -Token o de la variable de entorno SONAR_TOKEN (nunca lo guardes en el repo).
    Crealo en SonarQube: My Account > Security > Generate Token (tipo "Global Analysis Token").

.EXAMPLE
    $env:SONAR_TOKEN = "sqa_..."
    .\sonar-scan.ps1                                  # los 4 servicios
    .\sonar-scan.ps1 -Services order-service          # solo uno
    .\sonar-scan.ps1 -SkipTests                       # sin pruebas (Sonar no tendra cobertura)
    .\sonar-scan.ps1 -HostUrl https://sonar.miempresa.com
#>
[CmdletBinding()]
param(
    [string[]]$Services = @("auth-service", "driver-service", "order-service", "attachment-service"),
    [string]$HostUrl    = "http://localhost:9000",
    [string]$Token      = $env:SONAR_TOKEN,
    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($Token)) {
    Write-Host "Falta el token: define `$env:SONAR_TOKEN o pasa -Token." -ForegroundColor Red
    exit 2
}

try {
    $status = Invoke-RestMethod -Uri "$HostUrl/api/system/status" -TimeoutSec 10
    if ($status.status -ne "UP") {
        Write-Host "SonarQube en $HostUrl responde pero su estado es '$($status.status)'. Espera a que este UP." -ForegroundColor Yellow
        exit 2
    }
} catch {
    Write-Host "No se pudo contactar con SonarQube en $HostUrl. Esta levantado? (docker compose -f sonarqube/docker-compose.yml up -d)" -ForegroundColor Red
    exit 2
}

$failed = @()
foreach ($svc in $Services) {
    $dir = Join-Path $PSScriptRoot $svc
    Write-Host "`n=== $svc ===" -ForegroundColor Cyan

    # jacoco.haltOnFailure=false: si la cobertura baja del 80% el analisis se envia igualmente;
    # el umbral lo controla entonces el Quality Gate de SonarQube.
    $mvnArgs = @("-B", "verify", "sonar:sonar",
                 "-Dsonar.host.url=$HostUrl",
                 "-Djacoco.haltOnFailure=false")
    if ($SkipTests) { $mvnArgs += "-DskipTests" }

    Push-Location $dir
    try {
        # El token va por variable de entorno para que no aparezca en la linea de comandos.
        $env:SONAR_TOKEN = $Token
        & .\mvnw.cmd @mvnArgs
        if ($LASTEXITCODE -ne 0) { $failed += $svc }
    } finally {
        Pop-Location
    }
}

Write-Host ""
if ($failed.Count -gt 0) {
    Write-Host "Fallaron: $($failed -join ', ')" -ForegroundColor Red
    exit 1
}
Write-Host "Analisis enviados. Resultados en $HostUrl/projects" -ForegroundColor Green
