# 本地一键部署：构建 -> 上传 -> 服务器重建
# 用法：pwsh -File scripts/deploy.ps1
$ErrorActionPreference = 'Stop'

$RepoRoot  = Split-Path -Parent $PSScriptRoot
$Key       = Join-Path $env:USERPROFILE '.ssh\id_ed25519'
$Target    = 'fanhua@173.231.39.200'
$RemoteDir = '~/projects/girlfriend'
$Jar       = Join-Path $RepoRoot 'girlfriend-server\target\girlfriend-server-0.1.0-SNAPSHOT.jar'
$MavenRepo = 'D:\maven-repo'

Write-Host '[1/4] 构建' -ForegroundColor Cyan
$env:JAVA_HOME = 'D:\Software\ZuluJDK25'
$env:Path = "D:\Software\Maven\bin;D:\Software\ZuluJDK25\bin;$env:Path"
Push-Location (Join-Path $RepoRoot 'girlfriend-server')
try {
    & mvn -B "-Dmaven.repo.local=$MavenRepo" package
    if ($LASTEXITCODE -ne 0) { throw 'mvn 构建失败' }
} finally {
    Pop-Location
}

Write-Host '[2/4] 上传产物' -ForegroundColor Cyan
& ssh -i $Key -o BatchMode=yes $Target "mkdir -p $RemoteDir/deployment $RemoteDir/scripts"
& scp -i $Key -o BatchMode=yes $Jar "${Target}:${RemoteDir}/deployment/app.jar"
& scp -i $Key -o BatchMode=yes (Join-Path $RepoRoot 'deployment\docker-compose.yml') "${Target}:${RemoteDir}/deployment/"
& scp -i $Key -o BatchMode=yes (Join-Path $RepoRoot 'deployment\Dockerfile') "${Target}:${RemoteDir}/deployment/"
& scp -i $Key -o BatchMode=yes (Join-Path $RepoRoot 'scripts\deploy.sh') "${Target}:${RemoteDir}/scripts/"

Write-Host '[3/4] 服务器重建' -ForegroundColor Cyan
& ssh -i $Key -o BatchMode=yes $Target "chmod +x $RemoteDir/scripts/deploy.sh && $RemoteDir/scripts/deploy.sh"

Write-Host '[4/4] 公网验证' -ForegroundColor Cyan
& curl.exe -s --max-time 15 'https://services.fanhua.moe/gf/api/v1/system/health'
Write-Host ''
