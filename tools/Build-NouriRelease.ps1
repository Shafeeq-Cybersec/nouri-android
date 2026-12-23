# Windows build helper. Supply the registered upload identity only to Gradle.
[CmdletBinding()]
param([switch]$Play, [switch]$Offline)
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:USERPROFILE '.android/nouri-upload'
$privateFile = Join-Path $dir 'nouri-upload.p12'
$protectedPassword = Join-Path $dir 'store.dpapi'
if (!(Test-Path -LiteralPath $privateFile) -or !(Test-Path -LiteralPath $protectedPassword)) {
    throw 'Upload identity missing. Restore it from private storage or configure Gradle via environment variables.'
}
if ($env:NOURI_UPLOAD_STORE -or $env:NOURI_STORE_PASSWORD -or $env:NOURI_UPLOAD_ALIAS -or $env:NOURI_KEY_PASSWORD) {
    throw 'Signing environment already set. Use the Gradle tasks directly.'
}
Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    $env:NOURI_UPLOAD_STORE = $privateFile
    $env:NOURI_UPLOAD_ALIAS = 'nouri-upload'
    $secret = Get-Content -LiteralPath $protectedPassword | ConvertTo-SecureString
    $env:NOURI_STORE_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
    $env:NOURI_KEY_PASSWORD = $env:NOURI_STORE_PASSWORD
    $tasks = @(':app:bundleRelease', ':app:assembleRelease', ':app:lintRelease', ':app:testDebugUnitTest')
    if ($Play) { $tasks = @(':app:playCandidate') }
    $options = @('--no-daemon','--max-workers=1','-Dorg.gradle.jvmargs=-Xmx1700m -XX:+UseSerialGC -Dfile.encoding=UTF-8','-Pkotlin.compiler.execution.strategy=in-process')
    if ($Offline) { $options += '--offline' }
    & .\gradlew.bat @options @tasks
    if ($LASTEXITCODE) { throw "Release build failed with exit code $LASTEXITCODE" }
} finally {
    $env:NOURI_STORE_PASSWORD = $null
    $env:NOURI_KEY_PASSWORD = $null
    $env:NOURI_UPLOAD_ALIAS = $null
    $env:NOURI_UPLOAD_STORE = $null
    if ($secret) { $secret.Dispose() }
    Pop-Location
}
