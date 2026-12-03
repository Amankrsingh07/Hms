param(
    [Parameter(Mandatory = $true)][string]$ClientId,
    [string]$SenderEmail = 'sachin9973259472@outlook.com'
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$envFile = Join-Path $projectRoot '.env'
$tokenDirectory = Join-Path $projectRoot 'target\hospital-oauth'
$tokenFile = Join-Path $tokenDirectory 'refresh-token.txt'
New-Item -ItemType Directory -Path $tokenDirectory -Force | Out-Null
& icacls.exe $tokenDirectory /inheritance:r /grant:r "$($env:USERNAME):(OI)(CI)F" | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not restrict access to the local OAuth token cache.' }

$scope = 'https://outlook.office.com/SMTP.Send offline_access'
$device = Invoke-RestMethod -Method Post -Uri 'https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode' -ContentType 'application/x-www-form-urlencoded' -Body @{
    client_id = $ClientId
    scope = $scope
}
Write-Host $device.message
$deadline = (Get-Date).AddSeconds([int]$device.expires_in)
$interval = [Math]::Max(5, [int]$device.interval)
do {
    Start-Sleep -Seconds $interval
    try {
        $token = Invoke-RestMethod -Method Post -Uri 'https://login.microsoftonline.com/consumers/oauth2/v2.0/token' -ContentType 'application/x-www-form-urlencoded' -Body @{
            grant_type = 'urn:ietf:params:oauth:grant-type:device_code'
            client_id = $ClientId
            device_code = $device.device_code
        }
        break
    } catch {
        $oauthError = $null
        try { $oauthError = $_.ErrorDetails.Message | ConvertFrom-Json } catch { }
        if ($oauthError.error -eq 'authorization_pending') { continue }
        if ($oauthError.error -eq 'slow_down') { $interval += 5; continue }
        if ((Get-Date) -ge $deadline) { throw 'Microsoft device authorization expired. Run this script again.' }
        throw 'Microsoft did not authorize this app. Check the app registration supports personal Microsoft accounts and has delegated SMTP.Send permission.'
    }
} while ((Get-Date) -lt $deadline)

if ([string]::IsNullOrWhiteSpace($token.refresh_token)) { throw 'Microsoft did not return a refresh token. Ensure offline_access is permitted.' }
$temp = "$tokenFile.tmp"
[IO.File]::WriteAllText($temp, $token.refresh_token, [Text.UTF8Encoding]::new($false))
Move-Item -LiteralPath $temp -Destination $tokenFile -Force

$existing = @()
if (Test-Path $envFile) { $existing = @(Get-Content -LiteralPath $envFile) }
$keys = @{
    SHMS_SMTP_HOST = 'smtp-mail.outlook.com'
    SHMS_SMTP_PORT = '587'
    SHMS_SMTP_FROM = $SenderEmail
    SHMS_SMTP_USER = $SenderEmail
    SHMS_SMTP_CLIENT_ID = $ClientId
    SHMS_SMTP_AUTH = 'oauth2'
    SHMS_SMTP_STARTTLS = 'true'
}
$kept = @($existing | Where-Object { $_ -notmatch '^SHMS_SMTP_(HOST|PORT|FROM|USER|CLIENT_ID|AUTH|STARTTLS)=' })
foreach ($key in $keys.Keys) { $kept += "$key=$($keys[$key])" }
[IO.File]::WriteAllLines($envFile, $kept, [Text.UTF8Encoding]::new($false))
Write-Host 'Outlook OAuth authorization is complete. Restart Tomcat so the app loads the SMTP settings.'
