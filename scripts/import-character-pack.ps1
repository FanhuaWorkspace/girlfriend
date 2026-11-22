param(
    [Parameter(Mandatory = $true)][string]$PackDir,
    [Parameter(Mandatory = $true)][string]$Password,
    [string]$BaseUrl = 'https://services.fanhua.moe/gf/api/v1',
    [string]$Username = 'admin'
)

$ErrorActionPreference = 'Stop'

$manifestPath = Join-Path $PackDir 'manifest.yaml'
$biblePath = Join-Path $PackDir 'bible.md'
if (-not (Test-Path $manifestPath)) { throw "缺少 manifest.yaml: $manifestPath" }
if (-not (Test-Path $biblePath)) { throw "缺少 bible.md: $biblePath" }

$manifest = Get-Content $manifestPath -Raw -Encoding utf8
$bible = Get-Content $biblePath -Raw -Encoding utf8

$loginBody = @{ username = $Username; password = $Password } | ConvertTo-Json -Compress
$login = Invoke-RestMethod -Method Post -Uri "$BaseUrl/auth/login" -ContentType 'application/json' -Body $loginBody
$token = $login.data.accessToken
if (-not $token) { throw '登录失败：未拿到 token' }

$body = @{ manifest = $manifest; bible = $bible } | ConvertTo-Json -Compress -Depth 5
$result = Invoke-RestMethod -Method Post -Uri "$BaseUrl/character-packs/import" `
    -Headers @{ Authorization = "Bearer $token" } -ContentType 'application/json' -Body $body

Write-Host ("角色包导入完成：persona={0} created={1} version={2} status={3} duplicate={4}" -f `
    $result.data.personaPublicId, $result.data.personaCreated, $result.data.versionNumber, `
    $result.data.status, $result.data.duplicate)
