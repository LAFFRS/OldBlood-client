# OldBlood for Windows with its own Java: OldBlood-Windows.zip holds an OldBlood folder with OldBlood.exe,
# the launcher (app\OldBlood.jar) and a cut-down Java 21 (runtime\). Players unzip it and double-click
# OldBlood.exe: no Java install, so java.com's "latest" (still Java 8) can't get in the way.
#
#   powershell -ExecutionPolicy Bypass -File oldblood\build-windows.ps1 [-Jdk <folder>] [-Out <folder>]
#
# Needs a JDK 21+ (jlink and jpackage; JAVA_HOME, else the java on PATH) and a built launcher
# (gradle :launcher:jar). No WiX: this is a folder in a zip, not an installer. The launcher keeps itself
# up to date inside the folder (app\OldBlood.jar) and starts the client with the bundled runtime\bin\javaw.exe,
# so a new zip is only needed when the Java parts below change. publish.sh copies the zip into client-files,
# where /api/client-files/windows serves it.
param(
    [string]$Jdk,
    [string]$Out
)
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot   # runelite-client
if (!$Out) { $Out = Join-Path $Root 'oldblood-launcher\build\windows' }

if (!$Jdk) {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\jpackage.exe'))) { $Jdk = $env:JAVA_HOME }
    else {
        $java = (Get-Command java -ErrorAction Stop).Source
        $Jdk = Split-Path -Parent (Split-Path -Parent $java)
    }
}
$jlink = Join-Path $Jdk 'bin\jlink.exe'
$jpackage = Join-Path $Jdk 'bin\jpackage.exe'
foreach ($tool in $jlink, $jpackage) { if (!(Test-Path $tool)) { throw "No $tool : a JDK 21+ is needed (pass -Jdk)." } }

$launcherJar = Join-Path $Root 'oldblood-launcher\build\libs\OldBlood.jar'
if (!(Test-Path $launcherJar)) { throw "Build the launcher first: gradle :launcher:jar" }
$version = '1.1'
try {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($launcherJar)
    $entry = $zip.GetEntry('META-INF/MANIFEST.MF')
    $text = (New-Object IO.StreamReader($entry.Open())).ReadToEnd()
    $zip.Dispose()
    if ($text -match 'Implementation-Version:\s*([0-9.]+)') { $version = $Matches[1] }
} catch { }

# What the client and launcher use (jdeps --print-module-deps over the client's jars), plus what they load
# by name at run time: TLS (jdk.crypto.ec), Windows' own certificates (jdk.crypto.mscapi, the client's trust manager), character sets, zip file systems, the HTTP client, Windows
# accessibility, management and logging.
$modules = @(
    'java.base', 'java.desktop', 'java.naming', 'java.sql', 'java.net.http', 'java.management', 'java.logging',
    'java.prefs', 'java.xml', 'java.scripting', 'java.instrument', 'java.security.jgss',
    'jdk.httpserver', 'jdk.management', 'jdk.unsupported', 'jdk.unsupported.desktop', 'jdk.crypto.ec',
    'jdk.crypto.cryptoki', 'jdk.crypto.mscapi', 'jdk.charsets', 'jdk.zipfs', 'jdk.accessibility', 'jdk.localedata', 'jdk.net'
) -join ','

$work = Join-Path $Out 'work'
if (Test-Path $Out) { Remove-Item -Recurse -Force $Out }
New-Item -ItemType Directory -Force -Path $work | Out-Null

# 1. The runtime. Its bin\ (java.exe, javaw.exe) stays: the launcher starts the client and its own updates with it.
$runtime = Join-Path $work 'runtime'
& $jlink --add-modules $modules --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output $runtime
if ($LASTEXITCODE -ne 0) { throw "jlink failed" }
foreach ($exe in 'java.exe', 'javaw.exe') { if (!(Test-Path (Join-Path $runtime "bin\$exe"))) { throw "runtime has no bin\$exe" } }

# 2. The icon: a PNG-in-ICO made from the launcher's icon (Windows Vista and later read these).
$png = [IO.File]::ReadAllBytes((Join-Path $Root 'oldblood\art\icon.png'))
$ico = Join-Path $work 'OldBlood.ico'
$stream = New-Object IO.MemoryStream
$w = New-Object IO.BinaryWriter($stream)
$w.Write([UInt16]0); $w.Write([UInt16]1); $w.Write([UInt16]1)          # ICONDIR: reserved, type icon, 1 image
$w.Write([byte]128); $w.Write([byte]128); $w.Write([byte]0); $w.Write([byte]0)  # 128x128, no palette
$w.Write([UInt16]1); $w.Write([UInt16]32); $w.Write([UInt32]$png.Length); $w.Write([UInt32]22)
$w.Write($png); $w.Flush()
[IO.File]::WriteAllBytes($ico, $stream.ToArray())

# 3. The app folder: OldBlood.exe + app\OldBlood.jar + runtime\.
$inputDir = Join-Path $work 'input'
New-Item -ItemType Directory -Force -Path $inputDir | Out-Null
Copy-Item $launcherJar $inputDir
& $jpackage --type app-image --name OldBlood --input $inputDir --main-jar OldBlood.jar `
    --main-class oldblood.launcher.Launcher --runtime-image $runtime --icon $ico `
    --app-version $version --vendor OldBlood --description 'OldBlood launcher' --dest $work
if ($LASTEXITCODE -ne 0) { throw "jpackage failed" }
$app = Join-Path $work 'OldBlood'
foreach ($need in 'OldBlood.exe', 'app\OldBlood.jar', 'runtime\bin\javaw.exe') {
    if (!(Test-Path (Join-Path $app $need))) { throw "the app folder has no $need" }
}
Set-Content -Encoding ascii -Path (Join-Path $app 'README.txt') -Value @(
    'OldBlood for Windows',
    '',
    'Double-click OldBlood.exe to play. Java is included: you do not need to install it.',
    'Keep this folder somewhere you can write to (Desktop, Documents or your user folder, not Program Files),',
    'so the launcher can keep itself up to date.'
)

# 4. The zip.
$zipPath = Join-Path $Out 'OldBlood-Windows.zip'
[IO.Compression.ZipFile]::CreateFromDirectory($app, $zipPath, [IO.Compression.CompressionLevel]::Optimal, $true)
Remove-Item -Recurse -Force $work
$size = [math]::Round((Get-Item $zipPath).Length / 1MB, 1)
Write-Output "OldBlood-Windows.zip ($size MB, launcher $version): $zipPath"
