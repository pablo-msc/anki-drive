# Signs an Anki Drive release APK with the permanent key.
# apksigner asks for the passwords in this window. They are not saved.
# Usage: powershell -ExecutionPolicy Bypass -File sign_release.ps1 -Apk <unsigned.apk> [-UpdateFromOldKey]
param(
    [Parameter(Mandatory)] [string] $Apk,
    [string] $Key = "$env:USERPROFILE\AndroidKeys\anki-drive-release.jks",
    # Let the APK update an app that has the old key (Android 9 and later).
    [switch] $UpdateFromOldKey,
    # The old key is an Android debug key: its password is always "android".
    [string] $OldKey = "$env:USERPROFILE\.android\anki-drive-laptop.keystore",
    [string] $Lineage = "$env:USERPROFILE\AndroidKeys\anki-drive-lineage.bin"
)
$ErrorActionPreference = 'Stop'

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$signer = Get-ChildItem "$sdk\build-tools\*\lib\apksigner.jar" |
    Sort-Object { [version]($_.Directory.Parent.Name -replace '[^0-9.].*$') } | Select-Object -Last 1
if (-not $signer) { throw "apksigner is not in $sdk\build-tools. Install the Android SDK Build-Tools." }
$java = @("$env:ProgramFiles\Android\Android Studio\jbr\bin\java.exe", "$env:JAVA_HOME\bin\java.exe") |
    Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $java) { throw 'Java was not found. Install Android Studio, or set JAVA_HOME.' }

function Invoke-ApkSigner {
    & $java -jar $signer.FullName @args
    if ($LASTEXITCODE -ne 0) { throw "apksigner $($args[0]) failed." }
}

$Apk = (Resolve-Path $Apk).Path
$Key = (Resolve-Path $Key).Path
$out = if ($Apk -like '*-unsigned.apk') { $Apk -replace '-unsigned\.apk$', '.apk' } else { $Apk -replace '\.apk$', '-signed.apk' }
if (Test-Path $out) { throw "$out exists already. Move or delete it first." }

$signers = @('--ks', $Key)
if ($UpdateFromOldKey) {
    $OldKey = (Resolve-Path $OldKey).Path
    if (-not (Test-Path $Lineage)) {
        Write-Host 'Making the proof that the new key replaces the old key.'
        Invoke-ApkSigner rotate --out $Lineage --old-signer --ks $OldKey --ks-pass pass:android --new-signer --ks $Key
    }
    $signers = @('--ks', $OldKey, '--ks-pass', 'pass:android', '--next-signer') + $signers +
        @('--lineage', $Lineage, '--rotation-min-sdk-version', '28')
}
Invoke-ApkSigner sign @signers --v4-signing-enabled false --out $out $Apk
Invoke-ApkSigner verify --print-certs $out
Write-Host "Signed APK: $out"
