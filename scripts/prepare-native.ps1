$ErrorActionPreference = "Stop"
$Version = "2.21.0"
$OutDir = "app/libs"
$OutFile = Join-Path $OutDir "hev-socks5-tunnel.aar"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$Release = Invoke-RestMethod -Headers @{ "User-Agent" = "Clumsy-Mobile-build" } -Uri "https://api.github.com/repos/heiher/hev-socks5-tunnel/releases/tags/$Version"
$Asset = $Release.assets | Where-Object { $_.name -eq "hev-socks5-tunnel.aar" } | Select-Object -First 1
if (-not $Asset) { throw "hev-socks5-tunnel.aar was not found in release $Version" }
Invoke-WebRequest -Headers @{ "User-Agent" = "Clumsy-Mobile-build" } -Uri $Asset.browser_download_url -OutFile $OutFile
Write-Host "Downloaded $($Asset.name) to $OutFile"
