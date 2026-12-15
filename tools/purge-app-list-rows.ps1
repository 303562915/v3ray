<#
.SYNOPSIS
Deletes Appwrite app-list rows that were created after a given moment, used to undo a bulk
automatic contribution.

.DESCRIPTION
The Android client stores each contributed package name under a deterministic row ID
(sha256(packageName)[0..31]), so the rows are listed by `$createdAt` and then deleted one by one.
Listing works through the public table read permission; deleting needs an Appwrite API key with
`rows.read` + `rows.delete` on the `v3ray-app-list` project.

Run with -DryRun first: it prints every row that would be deleted and needs no key.

.EXAMPLE
pwsh tools/purge-app-list-rows.ps1 -DryRun

.EXAMPLE
$env:APPWRITE_API_KEY = 'standard_...'
pwsh tools/purge-app-list-rows.ps1 -Since '2026-12-14T19:00:00+08:00'
#>
[CmdletBinding()]
param(
    # API key of the Appwrite project; falls back to $env:APPWRITE_API_KEY.
    [string]$ApiKey = $env:APPWRITE_API_KEY,
    # Keep rows created before this instant; the default covers the bulk automatic contribution.
    [string]$Since = '2026-12-14T19:00:00+08:00',
    [string]$ProjectId = 'v3ray-app-list',
    [string]$DatabaseId = 'app-list',
    [string]$TableId = 'packages',
    [string]$Endpoint = 'https://sgp.cloud.appwrite.io/v1',
    # Optional HTTP proxy; the default connects directly and ignores HTTP(S)_PROXY, whose local
    # tunnel resets the TLS handshake with this endpoint.
    [string]$ProxyUrl = '',
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$rowsUrl = "$Endpoint/tablesdb/$DatabaseId/tables/$TableId/rows"

# Windows schannel cannot reach the revocation list here; the Appwrite endpoint itself is fine.
$curlNet = @('--ssl-no-revoke')
$curlNet += if ($ProxyUrl) { @('--proxy', $ProxyUrl) } else { @('--noproxy', '*') }

function Invoke-Curl([string[]]$Arguments) {
    $output = & curl.exe -sS --max-time 40 @curlNet @Arguments
    if ($LASTEXITCODE -ne 0) { throw "curl failed with exit code $LASTEXITCODE" }
    return $output
}

$sinceUtc = ([datetimeoffset]::Parse($Since, [cultureinfo]::InvariantCulture)).ToUniversalTime()
$sinceIso = $sinceUtc.ToString('yyyy-MM-ddTHH:mm:ss.fff+00:00')

$rows = New-Object System.Collections.Generic.List[object]
for ($offset = 0; ; $offset += 100) {
    $queries = @(
        (@{ method = 'greaterThanEqual'; attribute = '$createdAt'; values = @($sinceIso) } | ConvertTo-Json -Compress),
        (@{ method = 'limit'; values = @(100) } | ConvertTo-Json -Compress),
        (@{ method = 'offset'; values = @($offset) } | ConvertTo-Json -Compress),
        (@{ method = 'orderAsc'; values = @('$createdAt') } | ConvertTo-Json -Compress)
    ) | ForEach-Object { 'queries[]=' + [uri]::EscapeDataString($_) }
    $pageUrl = $rowsUrl + '?' + ($queries -join '&')
    $page = Invoke-Curl @('-H', "X-Appwrite-Project: $ProjectId", $pageUrl) | ConvertFrom-Json
    if (-not $page.rows) { break }
    foreach ($row in $page.rows) { $rows.Add($row) }
    if ($rows.Count -ge $page.total -or $page.rows.Count -lt 100) { break }
}

Write-Host "Rows created at or after $sinceIso : $($rows.Count)"
$rows | ForEach-Object {
    '{0}  {1}  {2}' -f ([datetime]$_.'$createdAt').ToLocalTime().ToString('yyyy-MM-dd HH:mm:ss'), $_.'$id', $_.packageName
}

if ($rows.Count -eq 0) { return }
if ($DryRun) {
    Write-Host 'Dry run: nothing deleted.'
    return
}
if ([string]::IsNullOrWhiteSpace($ApiKey)) {
    throw 'An Appwrite API key with rows.delete is required to delete; pass -ApiKey or set $env:APPWRITE_API_KEY.'
}

$deleted = 0
$failed = @()
foreach ($row in $rows) {
    $rowId = $row.'$id'
    # curl exits 0 for 4xx as well, so the status code is what tells a delete from a rejection.
    $status = & curl.exe -sS --max-time 30 -o NUL -w '%{http_code}' -X DELETE @curlNet `
        -H "X-Appwrite-Project: $ProjectId" -H "X-Appwrite-Key: $ApiKey" `
        "$rowsUrl/$rowId"
    if ($status -in @('200', '204')) { $deleted++ } else { $failed += "$rowId ($status)" }
}

Write-Host "Deleted $deleted of $($rows.Count) rows."
if ($failed.Count -gt 0) {
    Write-Host "Failed: $($failed.Count) row id(s) — rerun to retry (deletes are idempotent)."
    $failed | ForEach-Object { Write-Host "  $_" }
}
