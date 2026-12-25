# Builds a non-debuggable APK. The key stays outside this source tree, protected
# with the current Windows account's DPAPI. Keep it for future in-place upgrades.
param([switch] $Offline)
$ErrorActionPreference = 'Stop'
$tools = Join-Path $env:ANDROID_HOME 'build-tools\36.0.0'
$signer = Join-Path $tools 'apksigner.bat'
$keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe'
if (!(Test-Path $signer) -or !(Test-Path $keytool)) {
    throw 'Set JAVA_HOME and ANDROID_HOME first.'
}
Push-Location $PSScriptRoot
try {
    $flags = @()
    if ($Offline) { $flags += '--offline' }
    & .\gradlew.bat @flags :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
    if ($LASTEXITCODE) { throw 'Build failed.' }

    $homeDir = Join-Path $env:USERPROFILE '.android\preload-manager'
    $null = New-Item -ItemType Directory -Path $homeDir -Force
    $key = Join-Path $homeDir 'release.p12'
    $credential = Join-Path $homeDir 'password.xml'
    if (!(Test-Path $key) -and !(Test-Path $credential)) {
        $random = New-Object byte[] 32
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        $rng.GetBytes($random)
        $rng.Dispose()
        $env:PRELOAD_SIGN_PASSWORD = [Convert]::ToBase64String($random)
        $secret = ConvertTo-SecureString $env:PRELOAD_SIGN_PASSWORD -AsPlainText -Force
        $secret | Export-Clixml -LiteralPath $credential
        & $keytool -genkeypair -storetype PKCS12 -keystore $key -alias preload -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Preload Manager Local' -storepass:env PRELOAD_SIGN_PASSWORD
        if ($LASTEXITCODE) { throw 'Key creation failed.' }
    } else {
        $secret = Import-Clixml -LiteralPath $credential
        $env:PRELOAD_SIGN_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
    }
    $null = New-Item -ItemType Directory -Force -Path out
    $apk = 'out\PreloadManager.apk'
    & $signer sign --ks $key --ks-key-alias preload --ks-pass env:PRELOAD_SIGN_PASSWORD --v4-signing-enabled false --out $apk app\build\outputs\apk\release\app-release-unsigned.apk
    if ($LASTEXITCODE) { throw 'Signing failed.' }
    & $signer verify --verbose --print-certs $apk
    if ($LASTEXITCODE) { throw 'APK signature verification failed.' }
    Get-FileHash -Algorithm SHA256 -LiteralPath $apk
} finally {
    Remove-Item Env:PRELOAD_SIGN_PASSWORD -ErrorAction SilentlyContinue
    Pop-Location
}
