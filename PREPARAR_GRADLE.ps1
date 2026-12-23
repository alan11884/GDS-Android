param([Parameter(Mandatory=$true)][string]$GradleBat)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$gradle = (Resolve-Path $GradleBat).Path
$temp = Join-Path ([System.IO.Path]::GetTempPath()) ('gds-wrapper-' + [guid]::NewGuid())
New-Item -ItemType Directory -Path $temp | Out-Null
try {
    Set-Content -Path (Join-Path $temp 'settings.gradle') -Value "rootProject.name = 'wrapper-bootstrap'"
    & $gradle -p $temp wrapper --gradle-version 8.9 --distribution-type bin
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo generar el wrapper' }
    Copy-Item (Join-Path $temp 'gradlew') $root -Force
    Copy-Item (Join-Path $temp 'gradlew.bat') $root -Force
    Copy-Item (Join-Path $temp 'gradle/wrapper/gradle-wrapper.jar') (Join-Path $root 'gradle/wrapper/') -Force
    Copy-Item (Join-Path $temp 'gradle/wrapper/gradle-wrapper.properties') (Join-Path $root 'gradle/wrapper/') -Force
    Write-Host 'Wrapper generado. Abre GDS-Movil en Android Studio.'
} finally { Remove-Item $temp -Recurse -Force }
