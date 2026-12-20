param([ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version = '1.0.1')
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force -Path build/classes, 'release/older versions' | Out-Null
javac --release 17 -encoding UTF-8 -d build/classes src/*.java
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$staged = Join-Path (Resolve-Path build).Path "McsrDirections-$Version.jar"
jar --create --file $staged --main-class McsrDirections -C build/classes . -C src/resources . -C . LICENSE -C . COPYRIGHT
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$destination = "release/McsrDirections-$Version.jar"
Get-ChildItem -LiteralPath release -Filter 'McsrDirections-*.jar' -File | Where-Object { $_.Name -ne "McsrDirections-$Version.jar" } | ForEach-Object {
    $archive = Join-Path 'release/older versions' $_.Name
    if (Test-Path -LiteralPath $archive) { throw "Archive already exists: $archive" }
    Move-Item -LiteralPath $_.FullName -Destination $archive
}
Move-Item -LiteralPath $staged -Destination $destination -Force
Write-Host "Built $destination"
