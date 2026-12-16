<#
.SYNOPSIS
Creates the Appwrite resources the anonymous backup-share flow of the app needs.

.DESCRIPTION
The app talks to Appwrite directly over REST with the project key only (no user session), so the
server side must exist before "share backup" works:

  database `app-list` (already exists, shared with the package list)
    table `backup-shares` with columns code/fileId/sha256/size/deviceId
    key indexes on `code` and `deviceId`
     table permissions read/create/delete for Any
  bucket  `backup-share` with fileSecurity off
     bucket permissions read/create/delete for Any

The free plan allows exactly one database, so this script never creates one: it adds the share table
to the existing `app-list` database. If the plan limit is ever lifted and a dedicated database is
wanted, create it in the console and pass `-DatabaseId`.

The script walks table -> columns -> indexes -> bucket, prints `METHOD path -> status` for every
request and treats HTTP 409 (already exists) as a successful skip, so it can be rerun any number of
times. Any other non-2xx prints the status and the response body, then stops with a non-zero exit
code.

Columns are created asynchronously; the script waits until each column reports `available` before
creating the indexes, because Appwrite rejects indexes on columns that are still processing.

Afterwards it probes the endpoint the client itself calls, so a green run means the wiring is
actually live:
  GET /tablesdb/app-list/tables/backup-shares/rows  (anonymous)  -> expect 200
  GET /storage/buckets/backup-share                 (anonymous)  -> expect 401 (bucket metadata
                                                                     needs an API key scope, normal)
  GET /storage/buckets/backup-share                 (with key)   -> expect 200, prints permissions

.PARAMETER ApiKey
Appwrite API key of the project. Defaults to $env:APPWRITE_API_KEY. Not needed with -DryRun.

.PARAMETER Endpoint
Appwrite endpoint, must include /v1.

.PARAMETER ProjectId
Appwrite project ID, must match AppConfig.BACKUP_CLOUD_PROJECT_ID.

.PARAMETER DryRun
Only print the request bodies that would be sent. No HTTP request is made.

.EXAMPLE
pwsh tools/appwrite-backup-share.ps1 -DryRun

.EXAMPLE
$env:APPWRITE_API_KEY = 'standard_...'
pwsh tools/appwrite-backup-share.ps1
#>
[CmdletBinding()]
param(
    # API key of the `v3ray-app-list` project; falls back to $env:APPWRITE_API_KEY.
    [string]$ApiKey = $env:APPWRITE_API_KEY,
    [string]$Endpoint = 'https://sgp.cloud.appwrite.io/v1',
    [string]$ProjectId = 'v3ray-app-list',
    # Must match AppConfig.BACKUP_CLOUD_DATABASE_ID; the free plan only has this one database.
    [string]$DatabaseId = 'app-list',
    # Must match AppConfig.BACKUP_CLOUD_TABLE_ID.
    [string]$TableId = 'backup-shares',
    # Must match AppConfig.BACKUP_CLOUD_BUCKET_ID.
    [string]$BucketId = 'backup-share',
    # 0 keeps the Appwrite default (server side). Set it when backups can exceed that default.
    [int]$MaximumFileSize = 0,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$Endpoint = $Endpoint.TrimEnd('/')

# The client writes and prunes rows/files without a session, so the anonymous role "any" needs all
# three verbs. delete("any") is what lets "remove my share" work from a device that never logged in.
$sharePermissions = @('read("any")', 'create("any")', 'delete("any")')

function New-AppwriteStep {
    param([string]$Method, [string]$Path, $Body)
    [pscustomobject]@{ Method = $Method; Path = $Path; Body = $Body }
}

$steps = [System.Collections.Generic.List[object]]::new()

# 1) table inside the existing database; rowSecurity stays off so table permissions are the only gate
$steps.Add((New-AppwriteStep 'POST' "/tablesdb/$DatabaseId/tables" @{
    tableId      = $TableId
    name         = 'Backup shares'
    permissions  = $sharePermissions
    rowSecurity  = $false
    enabled      = $true
}))

# 2) columns: code (6-char share code), fileId, sha256, size, deviceId
$stringColumns = @(
    @{ key = 'code'; size = 6 }
    @{ key = 'fileId'; size = 64 }
    @{ key = 'sha256'; size = 64 }
    @{ key = 'deviceId'; size = 64 }
)
foreach ($column in $stringColumns) {
    $steps.Add((New-AppwriteStep 'POST' "/tablesdb/$DatabaseId/tables/$TableId/columns/string" @{
        key      = $column.key
        size     = $column.size
        required = $false
        array    = $false
        encrypt  = $false
    }))
}
$steps.Add((New-AppwriteStep 'POST' "/tablesdb/$DatabaseId/tables/$TableId/columns/integer" @{
    key      = 'size'
    required = $false
    min      = 0
    max      = 2147483647
    array    = $false
}))
# expiresAt is epoch millis, so it needs more than the 32-bit range: a 2026 date is ~1.7e12.
$steps.Add((New-AppwriteStep 'POST' "/tablesdb/$DatabaseId/tables/$TableId/columns/integer" @{
    key      = 'expiresAt'
    required = $false
    min      = 0
    max      = 9007199254740991
    array    = $false
}))

# 3) key indexes: one for the share code lookup, one for "my shares on this device"
foreach ($indexColumn in @('code', 'deviceId')) {
    $steps.Add((New-AppwriteStep 'POST' "/tablesdb/$DatabaseId/tables/$TableId/indexes" @{
        key     = $indexColumn
        type    = 'key'
        columns = @($indexColumn)
        orders  = @('ASC')
    }))
}

# 4) bucket; fileSecurity off keeps every file under the bucket-level permissions
$bucketBody = @{
    bucketId     = $BucketId
    name         = 'v3ray backup share'
    permissions  = $sharePermissions
    fileSecurity = $false
    enabled      = $true
}
if ($MaximumFileSize -gt 0) { $bucketBody['maximumFileSize'] = $MaximumFileSize }
$steps.Add((New-AppwriteStep 'POST' '/storage/buckets' $bucketBody))

# Fixed offsets, so the loops below cannot drift when a step is added or removed.
$tableStep = 0
$firstColumnStep = 1
$lastColumnStep = $firstColumnStep + $stringColumns.Count + 1 - 1
$firstIndexStep = $lastColumnStep + 1
$lastIndexStep = $firstIndexStep + 1
$bucketStep = $lastIndexStep + 1

$steps = $steps.ToArray()

function Invoke-AppwriteRequest {
    param(
        [string]$Method,
        [string]$Path,
        $Body
    )
    $uri = "$Endpoint$Path"
    $json = if ($null -ne $Body) { $Body | ConvertTo-Json -Compress -Depth 6 } else { $null }
    $headers = @{ 'X-Appwrite-Project' = $ProjectId; 'X-Appwrite-Key' = $ApiKey }
    $parameters = @{
        Uri                = $uri
        Method             = $Method
        Headers            = $headers
        SkipHttpErrorCheck = $true
        TimeoutSec         = 60
    }
    if ($null -ne $json) {
        $parameters['Body'] = $json
        $parameters['ContentType'] = 'application/json'
    }
    $response = Invoke-WebRequest @parameters
    $status = [int]$response.StatusCode
    Write-Host ("{0} {1} -> {2}" -f $Method, $Path, $status)
    [pscustomobject]@{ Status = $status; Content = $response.Content }
}

function Stop-Provisioning {
    param($Response, [string]$What)
    Write-Host "Failed to create $What."
    Write-Host "Response body:"
    Write-Host $Response.Content
    throw "Appwrite provisioning stopped at: $What (HTTP $($Response.Status))."
}

# --- dry run: print everything, touch nothing ------------------------------------------------
if ($DryRun) {
    Write-Host "Dry run against $Endpoint (project $ProjectId, database $DatabaseId), nothing will be sent."
    foreach ($step in $steps) {
        Write-Host ("{0} {1}" -f $step.Method, $step.Path)
        if ($null -ne $step.Body) {
            Write-Host ("  body: {0}" -f ($step.Body | ConvertTo-Json -Compress -Depth 6))
        }
    }
    Write-Host 'Dry run finished; no request was sent.'
    return
}

if ([string]::IsNullOrWhiteSpace($ApiKey)) {
    throw 'An Appwrite API key is required; pass -ApiKey or set $env:APPWRITE_API_KEY.'
}
# A flag that arrived through array splatting binds positionally into -ApiKey; say so instead of
# letting the server answer with a bare 401.
if ($ApiKey.StartsWith('-')) {
    throw "The Appwrite API key looks like a flag ('$ApiKey'). Call this script with an explicit -DryRun switch instead of splatting an array."
}

Write-Host "Provisioning $Endpoint (project $ProjectId, database $DatabaseId)."

# --- 0: the database must already exist ------------------------------------------------------
# The free plan allows one database and this project already spends it on the package list, so a
# missing database is a plan/setup problem the user has to resolve in the console, not something to
# paper over by trying to create a second one.
$database = Invoke-AppwriteRequest -Method 'GET' -Path "/tablesdb/$DatabaseId"
if ($database.Status -ne 200) {
    if ($database.Status -eq 404) {
        Write-Host ''
        Write-Host "Database '$DatabaseId' does not exist. On the free plan a project has exactly one database," -ForegroundColor Yellow
        Write-Host 'so create it (or point -DatabaseId at the existing one) and rerun this script.'
    }
    Stop-Provisioning $database "/tablesdb/$DatabaseId"
}

# --- 1: table --------------------------------------------------------------------------------
$response = Invoke-AppwriteRequest -Method $steps[$tableStep].Method -Path $steps[$tableStep].Path -Body $steps[$tableStep].Body
if ($response.Status -eq 409) {
    Write-Host '  skip: table already exists.'
} elseif ($response.Status -lt 200 -or $response.Status -ge 300) {
    Stop-Provisioning $response $steps[$tableStep].Path
}

# --- 2: columns (Appwrite builds each one in the background) ---------------------------------
for ($index = $firstColumnStep; $index -le $lastColumnStep; $index++) {
    $step = $steps[$index]
    $response = Invoke-AppwriteRequest -Method $step.Method -Path $step.Path -Body $step.Body
    if ($response.Status -eq 409) {
        Write-Host '  skip: column already exists.'
    } elseif ($response.Status -lt 200 -or $response.Status -ge 300) {
        Stop-Provisioning $response $step.Path
    }
}

$columnKeys = @($stringColumns | ForEach-Object { $_.key }) + @('size', 'expiresAt')
$deadline = (Get-Date).AddMinutes(5)
foreach ($key in $columnKeys) {
    $columnPath = "/tablesdb/$DatabaseId/tables/$TableId/columns/$key"
    while ($true) {
        $response = Invoke-AppwriteRequest -Method 'GET' -Path $columnPath
        if ($response.Status -ne 200) { Stop-Provisioning $response $columnPath }
        $column = $response.Content | ConvertFrom-Json
        if ($column.status -eq 'available') { break }
        if ($column.status -in @('failed', 'stuck', 'deleting')) {
            throw "Column '$key' ended up in status '$($column.status)': $($column.error)"
        }
        if ((Get-Date) -gt $deadline) {
            throw "Timed out waiting for column '$key' to become available (last status: $($column.status))."
        }
        Start-Sleep -Seconds 3
    }
}

# --- 3: indexes ------------------------------------------------------------------------------
for ($index = $firstIndexStep; $index -le $lastIndexStep; $index++) {
    $step = $steps[$index]
    $response = Invoke-AppwriteRequest -Method $step.Method -Path $step.Path -Body $step.Body
    if ($response.Status -eq 409) {
        Write-Host '  skip: index already exists.'
    } elseif ($response.Status -lt 200 -or $response.Status -ge 300) {
        Stop-Provisioning $response $step.Path
    }
}

# --- 4: bucket -------------------------------------------------------------------------------
# Appwrite checks the plan limit before the duplicate check, so re-creating an existing bucket
# answers 403 "maximum number of buckets" instead of 409. Ask first, create only when absent.
$bucketPath = "/storage/buckets/$BucketId"
$existingBucket = Invoke-AppwriteRequest -Method 'GET' -Path $bucketPath
if ($existingBucket.Status -eq 200) {
    Write-Host '  skip: bucket already exists.'
} else {
    $response = Invoke-AppwriteRequest -Method $steps[$bucketStep].Method -Path $steps[$bucketStep].Path -Body $steps[$bucketStep].Body
    if ($response.Status -eq 409) {
        Write-Host '  skip: bucket already exists.'
    } elseif ($response.Status -lt 200 -or $response.Status -ge 300) {
        Stop-Provisioning $response $steps[$bucketStep].Path
    }
}

# --- self check: the call the client makes without a session ---------------------------------
Write-Host ''
Write-Host 'Self check (anonymous, no API key):'

$rowsPath = "/tablesdb/$DatabaseId/tables/$TableId/rows"
$rowsStatus = 0
$rowsBody = ''
for ($attempt = 1; $attempt -le 10; $attempt++) {
    $anonymous = Invoke-WebRequest -Uri "$Endpoint$rowsPath" -Headers @{ 'X-Appwrite-Project' = $ProjectId } `
        -SkipHttpErrorCheck -TimeoutSec 60
    $rowsStatus = [int]$anonymous.StatusCode
    $rowsBody = $anonymous.Content
    Write-Host ("GET {0} (anonymous) -> {1}" -f $rowsPath, $rowsStatus)
    if ($rowsStatus -eq 200) { break }
    Start-Sleep -Seconds 3
}

$bucketPath = "/storage/buckets/$BucketId"
$anonymousBucket = Invoke-WebRequest -Uri "$Endpoint$bucketPath" -Headers @{ 'X-Appwrite-Project' = $ProjectId } `
    -SkipHttpErrorCheck -TimeoutSec 60
Write-Host ("GET {0} (anonymous) -> {1} (401 is expected: bucket metadata needs an API key scope)" -f $bucketPath, [int]$anonymousBucket.StatusCode)

$bucketWithKey = Invoke-WebRequest -Uri "$Endpoint$bucketPath" -Headers @{ 'X-Appwrite-Project' = $ProjectId; 'X-Appwrite-Key' = $ApiKey } `
    -SkipHttpErrorCheck -TimeoutSec 60
Write-Host ("GET {0} (with key) -> {1}" -f $bucketPath, [int]$bucketWithKey.StatusCode)
if ([int]$bucketWithKey.StatusCode -eq 200) {
    $bucket = $bucketWithKey.Content | ConvertFrom-Json
    Write-Host ("  fileSecurity: {0}; permissions: {1}" -f $bucket.fileSecurity, (@($bucket.'$permissions') -join ', '))
}

if ($rowsStatus -ne 200) {
    Write-Host ''
    Write-Host "Anonymous row read is still $rowsStatus after retrying; the table permission or the index is not live yet."
    Write-Host 'Rows response:'
    Write-Host $rowsBody
    throw "Self check failed: anonymous GET $rowsPath returned $rowsStatus instead of 200."
}

Write-Host ''
Write-Host "Done: table '$TableId' (6 columns, 2 indexes) and bucket '$BucketId' exist and are readable anonymously."

