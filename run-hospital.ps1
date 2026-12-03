param([switch]$Stop)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$envFile = Join-Path $projectRoot '.env'
if (-not (Test-Path $envFile)) { throw 'Project .env is missing.' }
foreach ($line in Get-Content $envFile) {
    if ($line -match '^([A-Z_]+)=(.*)$') { [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process') }
}
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-26.0.2.1'
$env:CATALINA_HOME = 'C:\Users\Abhishek\Documents\Codex\tools\apache-tomcat-10.1.35\apache-tomcat-10.1.36\apache-tomcat-10.1.36'
$env:CATALINA_BASE = Join-Path $projectRoot 'target\hospital-tomcat-oauth'
$env:SHMS_SMTP_REFRESH_TOKEN_FILE = Join-Path $projectRoot 'target\hospital-oauth\refresh-token.txt'
if ($Stop) {
    & (Join-Path $env:CATALINA_HOME 'bin\shutdown.bat')
} else {
    $portBusy = @(Get-NetTCPConnection -LocalPort 49182 -State Listen -ErrorAction SilentlyContinue).Count -gt 0
    if ($portBusy) { throw 'Port 49182 is already active. Stop this server with .\run-hospital.ps1 -Stop before starting again.' }
    $sourceWar = Join-Path $projectRoot 'target\smart-hms.war'
    $deployWar = Join-Path $env:CATALINA_BASE 'webapps\smart-hms.war'
    if ((Test-Path $sourceWar) -and ((-not (Test-Path $deployWar)) -or ((Get-Item $sourceWar).LastWriteTime -gt (Get-Item $deployWar).LastWriteTime))) {
        Copy-Item -LiteralPath $sourceWar -Destination $deployWar -Force
    }
    & (Join-Path $env:CATALINA_HOME 'bin\catalina.bat') run
}
