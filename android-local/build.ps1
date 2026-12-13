param(
    [string]$Gradle,
    [string[]]$Tasks = @('testPhoneDebugUnitTest', 'testWatchDebugUnitTest', 'assemblePhoneDebug', 'assembleWatchDebug')
)
$ErrorActionPreference = 'Stop'
if (-not $Gradle) {
    $cached = Get-ChildItem -LiteralPath (Join-Path $env:USERPROFILE '.gradle\wrapper\dists\gradle-8.13-bin') -Filter gradle.bat -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cached) { $Gradle = $cached.FullName }
    else { throw 'Provide -Gradle with a Gradle 8.13 executable path.' }
}
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to JDK 17 before building.' }
if (-not $env:ANDROID_HOME -and -not $env:ANDROID_SDK_ROOT) { throw 'Set ANDROID_HOME to the Android SDK directory.' }
$root = (Resolve-Path -LiteralPath $PSScriptRoot).Path
$drive = @('W:', 'V:', 'U:', 'T:') | Where-Object { -not (Test-Path "$_\") } | Select-Object -First 1
if (-not $drive) { throw 'No free temporary drive letter is available.' }
& subst $drive $root
if ($LASTEXITCODE -ne 0) { throw 'Could not map the temporary build drive.' }
try {
    & $Gradle --project-dir "$drive\" --no-daemon --console=plain @Tasks
    $result = $LASTEXITCODE
}
finally { & subst $drive /D }
exit $result
