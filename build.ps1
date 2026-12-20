$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force -Path build | Out-Null
javac --release 17 -encoding UTF-8 -d build src/McsrDirections.java
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
jar --create --file McsrDirections.jar --main-class McsrDirections -C build .
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host 'Built McsrDirections.jar'

