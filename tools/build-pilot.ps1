# Build from the repository root or invoke by absolute path. No uploads.
$ErrorActionPreference = "Stop"
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    New-Item -ItemType Directory -Path .local,dist -Force | Out-Null
    if (Test-Path .local/java) {
        $env:JAVA_HOME = (Get-ChildItem .local/java -Directory -Filter 'jdk-17*' | Select-Object -First 1).FullName
    }
    if ($env:JAVA_HOME) { $env:Path = "$env:JAVA_HOME\bin;$env:Path" }
    if (Test-Path .local/android/build-tools/35.0.0) {
        $env:ANDROID_HOME = "$PWD\.local\android"
        $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
        $env:ANDROID_USER_HOME = "$PWD\.local\user"
    }
    if (!(Test-Path "$env:ANDROID_HOME\build-tools\35.0.0\apksigner.bat")) {
        throw "Set ANDROID_HOME to an SDK with platform 35 and Build Tools 35.0.0."
    }
    if (!(Test-Path .local/pilot.secret) -and !(Test-Path .local/pilot.p12)) {
        $bytes = New-Object byte[] 32
        $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
        $env:SIGN_AID_LOCAL = [Convert]::ToBase64String($bytes)
        try {
            keytool -genkeypair -keystore .local/pilot.p12 -storetype pkcs12 -storepass:env SIGN_AID_LOCAL -alias pilot -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=Sign Aid Private Pilot"
            if ($LASTEXITCODE) { throw "Pilot key generation failed" }
            Set-Content -Path .local/pilot.secret -Value $env:SIGN_AID_LOCAL -Encoding ascii
        } finally { Remove-Item Env:\SIGN_AID_LOCAL }
    }
    if (!(Test-Path .local/pilot.p12) -or !(Test-Path .local/pilot.secret)) {
        throw "Restore the missing pilot signing file from private storage."
    }
    $gradle = ".\gradlew.bat"
    if (Test-Path .local/tools/gradle-8.11.1/bin/gradle.bat) {
        $gradle = ".\.local\tools\gradle-8.11.1\bin\gradle.bat"
        $env:GRADLE_USER_HOME = "$PWD\.local\gradle-user"
    }
    & $gradle --console=plain testPilotUnitTest lintPilot assemblePilot
    if ($LASTEXITCODE) { throw "Android build or checks failed" }
    $apk = "app/build/outputs/apk/pilot/app-pilot.apk"
    & "$env:ANDROID_HOME\build-tools\35.0.0\apksigner.bat" verify --print-certs $apk
    if ($LASTEXITCODE) { throw "Unverified APK" }
    $permissions = & "$env:ANDROID_HOME\build-tools\35.0.0\aapt.exe" dump permissions $apk
    if ($LASTEXITCODE -or !($permissions -match "android.permission.CAMERA") -or ($permissions -match "android.permission.(INTERNET|RECORD_AUDIO)")) {
        throw "Unexpected permission manifest"
    }
    Copy-Item -LiteralPath $apk -Destination dist/SignAid-pilot.apk
    $hash = (Get-FileHash dist/SignAid-pilot.apk).Hash.ToLowerInvariant()
    Set-Content -Encoding ascii -Path dist/SignAid-pilot.apk.sha256 -Value "$hash  SignAid-pilot.apk"
    Write-Output "Verified dist/SignAid-pilot.apk  $hash"
} finally {
    Pop-Location
}
