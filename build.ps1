$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$server = 'E:\LLSMP\LagLegal\server'
$javac = 'C:\Program Files\Java\jdk-25.0.4\bin\javac.exe'
$jarTool = 'C:\Program Files\Java\jdk-25.0.4\bin\jar.exe'

if (-not (Test-Path $javac)) { throw "javac não encontrado: $javac" }
if (-not (Test-Path $server)) { throw "servidor não encontrado: $server" }

$libs = @(Get-ChildItem -LiteralPath "$server\libraries" -Recurse -Filter '*.jar' |
        ForEach-Object { $_.FullName.Replace('\', '/') })
$api = "$server\libraries\io\papermc\paper\paper-api\26.3.build.278-stable\paper-api-26.3.build.278-stable.jar".Replace('\', '/')
$cp = ($libs + $api) -join ';'

$classes = (Join-Path $root 'build\classes').Replace('\', '/')
$buildDir = Join-Path $root 'build'
New-Item -ItemType Directory -Force -Path $classes | Out-Null
Get-ChildItem $classes -Recurse -File | Remove-Item -Force

$sources = @(Get-ChildItem -LiteralPath "$root\src\main\java" -Recurse -Filter '*.java' |
        ForEach-Object { $_.FullName.Replace('\', '/') })
$argFile = Join-Path $buildDir 'javac.args'
$quotedSources = $sources | ForEach-Object { '"' + $_ + '"' }
[System.IO.File]::WriteAllLines($argFile, @(
    '-encoding', 'UTF-8',
    '--release', '21',
    '-cp', "`"$cp`"",
    '-d', "`"$classes`"",
    '-Xlint:all',
    '-nowarn'
) + $quotedSources, (New-Object System.Text.UTF8Encoding($false)))

& $javac "@$argFile"
if ($LASTEXITCODE -ne 0) { throw "javac falhou com código $LASTEXITCODE" }

Get-ChildItem -LiteralPath "$root\src\main\resources" -File | ForEach-Object {
    Copy-Item -LiteralPath $_.FullName -Destination $classes -Force
}
$outJar = Join-Path $buildDir 'AnvilDisenchant-1.0.0.jar'
if (Test-Path $outJar) { Remove-Item -LiteralPath $outJar -Force }
Push-Location $classes
try {
    & $jarTool cf $outJar .
    if ($LASTEXITCODE -ne 0) { throw "jar falhou com código $LASTEXITCODE" }
} finally { Pop-Location }

"BUILD OK: $outJar"
