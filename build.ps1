$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$java = Get-Command java -ErrorAction SilentlyContinue
if (-not $java) { throw 'Install JDK 21 (not only a JRE) and add it to PATH.' }
$javac = Get-Command javac -ErrorAction SilentlyContinue
if (-not $javac) { throw 'Install JDK 21 and add it to PATH.' }
$version = '8.14.3'
$tools = Join-Path $PSScriptRoot '.build-tools'
$gradle = Join-Path $tools "gradle-$version\bin\gradle.bat"
if (-not (Test-Path $gradle)) {
    New-Item -ItemType Directory -Force -Path $tools | Out-Null
    $archive = Join-Path $tools "gradle-$version-bin.zip"
    $url = "https://services.gradle.org/distributions/gradle-$version-bin.zip"
    Write-Host 'Downloading official Gradle distribution...'
    Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $archive
    $expected = (Invoke-WebRequest -UseBasicParsing -Uri "$url.sha256").Content.Trim().Split(' ')[0]
    $actual = (Get-FileHash -Algorithm SHA256 $archive).Hash
    if ($actual -ne $expected) { throw 'Gradle SHA-256 verification failed.' }
    Expand-Archive -Path $archive -DestinationPath $tools -Force
    Remove-Item $archive
}
& $gradle --no-daemon build --stacktrace
if ($LASTEXITCODE -ne 0) { throw 'Build failed. Review the errors above or share build-log.txt.' }
$jar = Join-Path $PSScriptRoot 'build\libs\lockout-reborn-0.2.5.jar'
if (-not (Test-Path $jar)) { throw 'Expected output JAR not found.' }
Write-Host "Built $jar"
