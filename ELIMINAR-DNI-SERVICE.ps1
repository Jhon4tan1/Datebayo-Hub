param([string]$ProjectRoot = $PSScriptRoot)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath $ProjectRoot).Path
if (-not (Test-Path -LiteralPath (Join-Path $root 'pom.xml') -PathType Leaf)) {
    throw 'Ejecuta este script desde la raíz del proyecto, donde está pom.xml.'
}

$service = Join-Path $root 'src\main\java\com\utp\service\DniService.java'
if (Test-Path -LiteralPath $service -PathType Leaf) {
    Remove-Item -LiteralPath $service -Force
}

$configFiles = @(
    (Join-Path $root 'src\main\resources\config.properties'),
    (Join-Path $root 'src\main\resources\config.local.properties'),
    (Join-Path $root 'src\main\resources\config.local.properties.example')
)
$removedSettingCount = 0
foreach ($configFile in $configFiles) {
    if (-not (Test-Path -LiteralPath $configFile -PathType Leaf)) { continue }
    $lines = [System.IO.File]::ReadAllLines($configFile, [System.Text.Encoding]::UTF8)
    $kept = @($lines | Where-Object {
        $_ -notmatch '(?i)decolecta|datebayo\.api\.dni\.|DATEBAYO_API_DNI_TOKEN'
    })
    $removedSettingCount += $lines.Count - $kept.Count
    [System.IO.File]::WriteAllLines($configFile, $kept, [System.Text.UTF8Encoding]::new($false))
}

Write-Host 'Se retiró la consulta externa de identidad por DNI.'
Write-Host 'Se conservaron la conexión PostgreSQL y el resto de la configuración.'
Write-Host "Líneas de configuración específicas del servicio retiradas: $removedSettingCount"
