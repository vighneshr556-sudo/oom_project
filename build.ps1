param(
    [ValidateSet('build', 'run', 'demo', 'test')]
    [string]$Task = 'build'
)

$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
    $jdkBin = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' } else { $null }
    $compiler = if ($jdkBin) { Join-Path $jdkBin 'javac.exe' } else { 'javac' }
    $runtime = if ($jdkBin) { Join-Path $jdkBin 'java.exe' } else { 'java' }
    $roots = @('src')
    $output = 'build/classes'
    if ($Task -eq 'test') {
        $roots += 'tests'
        $output = 'build/test-classes'
    }
    $sources = @(Get-ChildItem -LiteralPath $roots -Recurse -File -Filter '*.java' |
        ForEach-Object { $_.FullName })
    New-Item -ItemType Directory -Force -Path $output | Out-Null
    & $compiler --release 17 -encoding UTF-8 -d $output $sources
    if ($LASTEXITCODE -ne 0) { throw "javac exited with code $LASTEXITCODE" }
    switch ($Task) {
        'run'  { & $runtime -cp $output Main }
        'demo' { & $runtime -cp $output Main --demo }
        'test' { & $runtime -cp $output tests.AllTests }
    }
    if ($LASTEXITCODE -ne 0) { throw "Java exited with code $LASTEXITCODE" }
} finally {
    Pop-Location
}
