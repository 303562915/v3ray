<#
.SYNOPSIS
    生成 v3ray 的发布签名证书，并写入 GitHub Actions secrets。

.DESCRIPTION
    只在本机运行一次。证书与口令保存在 signing/ 目录（已在 .gitignore 中忽略）。
    之后所有构建均由 GitHub Actions 完成，本机不再出包。

.EXAMPLE
    pwsh tools/gen-keystore.ps1 -Repo 303562915/v3ray
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$Repo,
    [string]$Alias = "v3ray"
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
$outDir = Join-Path $root "signing"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$keystorePath = Join-Path $outDir "v3ray-release.jks"
$credPath = Join-Path $outDir "credentials.txt"

if (Test-Path $keystorePath) {
    throw "signing/v3ray-release.jks 已存在。换证书会导致已安装用户无法覆盖升级，确认要重来请先手动移走该文件。"
}

$alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
$password = -join (1..32 | ForEach-Object { $alphabet[(Get-Random -Maximum $alphabet.Length)] })

& keytool -genkeypair -v `
    -keystore $keystorePath `
    -alias $Alias `
    -keyalg RSA `
    -keysize 4096 `
    -validity 10000 `
    -storepass $password `
    -keypass $password `
    -dname "CN=v3ray, OU=v3ray, O=v3ray, L=NA, ST=NA, C=CN"
if ($LASTEXITCODE -ne 0) { throw "keytool 执行失败" }

Set-Content -Path $credPath -Value @(
    "keystore=$keystorePath",
    "alias=$Alias",
    "storePassword=$password",
    "keyPassword=$password"
) -Encoding utf8

$base64Path = Join-Path $outDir "keystore.b64"
[Convert]::ToBase64String([IO.File]::ReadAllBytes($keystorePath)) |
    Set-Content -Path $base64Path -NoNewline -Encoding ascii

& gh secret set APP_KEYSTORE_BASE64 --repo $Repo --body (Get-Content $base64Path -Raw)
& gh secret set APP_KEYSTORE_PASSWORD --repo $Repo --body $password
& gh secret set APP_KEY_ALIAS --repo $Repo --body $Alias
& gh secret set APP_KEY_PASSWORD --repo $Repo --body $password

Write-Host ""
Write-Host "签名证书已生成: $keystorePath"
Write-Host "口令记录在:     $credPath  (勿提交、勿丢失)"
Write-Host "secrets 已写入: $Repo"
Write-Host ""
Write-Host "下一步：推送一个 tag 触发正式出包，例如  git tag v2.4.5 && git push origin v2.4.5"
