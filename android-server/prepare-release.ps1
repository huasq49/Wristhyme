param([string]$Version = '2.2.2', [int]$VersionCode = 222)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = (Resolve-Path -LiteralPath $PSScriptRoot).Path
$output = Join-Path $root 'release222'
New-Item -ItemType Directory -Path $output -Force | Out-Null
$variants = [ordered]@{}
foreach ($variant in @('phone', 'watch')) {
    $title = (Get-Culture).TextInfo.ToTitleCase($variant)
    $testsPath = Join-Path $root "app\build\test-results\test${title}ReleaseUnitTest"
    $reports = @(Get-ChildItem -LiteralPath $testsPath -Filter 'TEST-*.xml')
    if ($reports.Count -eq 0) { throw "No Release test results for $variant" }
    $count = 0
    foreach ($file in $reports) {
        $suite = ([xml](Get-Content -LiteralPath $file.FullName -Raw)).testsuite
        if ([int]$suite.failures -ne 0 -or [int]$suite.errors -ne 0 -or [int]$suite.skipped -ne 0) {
            throw "Incomplete or failing suite: $($suite.name)"
        }
        $count += [int]$suite.tests
    }
    if ($count -lt 251) { throw "Too few tests for $variant" }
    $lintPath = Join-Path $root "app\build\reports\lint-results-${variant}Release.xml"
    $issues = @(([xml](Get-Content -LiteralPath $lintPath -Raw)).issues.issue)
    if (@($issues | Where-Object { $_.severity -in @('Error', 'Fatal') }).Count -gt 0) {
        throw "Release lint failed for $variant"
    }
    $built = Join-Path $root "app\build\outputs\apk\$variant\release\app-$variant-release-unsigned.apk"
    $metadata = Get-Content -LiteralPath (Join-Path (Split-Path $built) 'output-metadata.json') -Raw | ConvertFrom-Json
    $expectedId = if ($variant -eq 'phone') { 'cn.tolike.wristhyme.phone' } else { 'cn.tolike.wristhyme' }
    if ($metadata.applicationId -ne $expectedId -or $metadata.elements.Count -ne 1 -or
        $metadata.elements[0].versionName -ne $Version -or $metadata.elements[0].versionCode -ne $VersionCode) {
        throw "Release metadata does not match $variant $Version"
    }
    $prefix = if ($variant -eq 'phone') { 'Wristhyme-Phone' } else { 'Wristhyme' }
    $name = "$prefix-$Version-UNSIGNED.apk"
    Copy-Item -LiteralPath $built -Destination (Join-Path $output $name) -Force
    $apk = Get-Item -LiteralPath (Join-Path $output $name)
    $hash = (Get-FileHash -LiteralPath $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    $variants[$variant] = [ordered]@{
        applicationId = $expectedId
        versionName = $Version
        versionCode = $VersionCode
        artifact = $name
        sha256 = $hash
        bytes = $apk.Length
        releaseUnitTests = $count
        lintErrors = 0
        lintWarnings = @($issues | Where-Object { $_.severity -eq 'Warning' }).Count
        productionSigned = $false
        published = $false
    }
    "$hash  $name" | Set-Content -LiteralPath (Join-Path $output "$name.sha256") -Encoding ascii
}
$receipt = [ordered]@{
    status = 'release_built_not_signed_not_published'
    version = $Version
    versionCode = $VersionCode
    preparedAt = [DateTimeOffset]::UtcNow.ToString('o')
    expectedProductionCertificateSha256 = '882cd17ebe3b4af950362351ba5832f4f53f7adf6f7dca0a2eaac4f2f732a41b'
    variants = $variants
    physicalDeviceTests = 'not_run'
    audioTests = 'not_run'
    uiTests = 'not_run'
    published = $false
}
$receipt | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $output 'release222-build.json') -Encoding utf8
$files = [System.Collections.Generic.List[System.IO.FileInfo]]::new()
Get-ChildItem -LiteralPath (Join-Path $root 'app\src') -File -Recurse | ForEach-Object { $files.Add($_) }
foreach ($name in @('app\build.gradle.kts', 'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties',
    'build.ps1', 'prepare-release.ps1', 'README.md', 'LICENSE', 'RELEASE_NOTES_2.2.2.md')) {
    $files.Add((Get-Item -LiteralPath (Join-Path $root $name)))
}
$sourcePath = Join-Path $output "Wristhyme-$Version-source.zip"
if (Test-Path -LiteralPath $sourcePath) { Remove-Item -LiteralPath $sourcePath }
$zip = [System.IO.Compression.ZipFile]::Open($sourcePath, [System.IO.Compression.ZipArchiveMode]::Create)
try {
    foreach ($file in $files) {
        $relative = [System.IO.Path]::GetRelativePath($root, $file.FullName).Replace('\', '/')
        if ($relative -match '(?i)(^|/)(local\.properties|signing[^/]*|\.env[^/]*)$|\.(jks|keystore|pem|key|apk)$|(^|/)(build|assets|\.gradle|\.kotlin)/') {
            throw "Forbidden source archive entry: $relative"
        }
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $file.FullName, "android/$relative") | Out-Null
    }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Join-Path $output 'release222-build.json'), 'release222-build.json') | Out-Null
    foreach ($variant in @('phone', 'watch')) {
        Get-ChildItem -LiteralPath (Join-Path $root "app\build\test-results\test$((Get-Culture).TextInfo.ToTitleCase($variant))ReleaseUnitTest") -Filter 'TEST-*.xml' | ForEach-Object {
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, "verification/$variant/$($_.Name)") | Out-Null
        }
        $lint = Join-Path $root "app\build\reports\lint-results-${variant}Release.xml"
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $lint, "verification/lint-$variant.xml") | Out-Null
    }
}
finally { $zip.Dispose() }
$sourceHash = (Get-FileHash -LiteralPath $sourcePath -Algorithm SHA256).Hash.ToLowerInvariant()
"$sourceHash  $([System.IO.Path]::GetFileName($sourcePath))" | Set-Content -LiteralPath "$sourcePath.sha256" -Encoding ascii
$receipt | ConvertTo-Json -Depth 8
