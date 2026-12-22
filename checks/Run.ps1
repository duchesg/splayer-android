[CmdletBinding()]
param(
    [string]$PlatformJar,
    [string]$JsonJar,
    [string]$JdkHome = $env:JAVA_HOME,
    [switch]$PublicCatalog
)
$ErrorActionPreference = 'Stop'
$root=Split-Path $PSScriptRoot -Parent
$src=Join-Path $root 'app\src\main\java\app\splayer\mobile'
$out=Join-Path $root 'local-build\tests'
$null=New-Item -ItemType Directory -Force -Path $out
if (-not $JdkHome) {throw 'Specify -JdkHome or JAVA_HOME'}
$compiler=Join-Path $JdkHome 'bin\javac.exe'
$java=Join-Path $JdkHome 'bin\java.exe'
$env:JAVA_TOOL_OPTIONS='-Duser.language=en -Dfile.encoding=UTF-8'
function Test-ExitCode {
    if ($LASTEXITCODE -ne 0) {throw "Check failed with code $LASTEXITCODE"}
}
& node.exe (Join-Path $PSScriptRoot 'SourceChecks.cjs')
Test-ExitCode
$local=@('Lrc','TimedText','EmbeddedLyrics','Loop','LyricMatcher','LyricExport','LyricStripper','CjkConvert','ReleaseNotes') | ForEach-Object {Join-Path $src "$_.java"}
& $compiler -encoding UTF-8 -d $out $local "$PSScriptRoot\LocalChecks.java" "$PSScriptRoot\EmbeddedChecks.java" "$PSScriptRoot\TimedLyricChecks.java" "$PSScriptRoot\LyricMatchChecks.java" "$PSScriptRoot\LyricStripperChecks.java" "$PSScriptRoot\Alpha11Checks.java"
Test-ExitCode
& $java -cp $out app.splayer.mobile.LocalChecks
Test-ExitCode
& $java -cp $out app.splayer.mobile.EmbeddedChecks
Test-ExitCode
& $java -cp $out app.splayer.mobile.TimedLyricChecks
Test-ExitCode
& $java -cp $out app.splayer.mobile.LyricMatchChecks
Test-ExitCode
& $java -cp $out app.splayer.mobile.LyricStripperChecks
Test-ExitCode
& $java -cp $out app.splayer.mobile.Alpha11Checks
Test-ExitCode
if ($PlatformJar -and $JsonJar) {
    if((Get-FileHash -LiteralPath $JsonJar -Algorithm SHA256).Hash -ne 'DFB7BAE2F404CFE0B72B4D23944698CB716B7665171812A0A4D0F5926C0FAC79'){throw 'Check the Android JSON dependency against the version in README.md'}
    $main=@('Net','AudioTransfer','CueSheet','Sources','SourceConfig','Online','Servers','Catalog','PublicCatalog','PublicAudio','Mixes','Song','Loop','Lrc','TimedText','CjkConvert','LastfmClient','NeteaseCrypto','NeteaseAuth') | ForEach-Object {Join-Path $src "$_.java"}
    $fixtures=(Get-ChildItem -LiteralPath "$PSScriptRoot\jvm" -Filter '*.java').FullName
    $cp="$JsonJar;$PlatformJar"
    & $compiler -encoding UTF-8 -cp $cp -d $out $main $fixtures "$PSScriptRoot\Alpha10Checks.java" "$PSScriptRoot\Alpha13Checks.java"
    Test-ExitCode
    $flags=@()
    if($PublicCatalog){$flags+='--public'}
    & $java -cp "$out;$cp" app.splayer.mobile.OnlineChecks $flags
    Test-ExitCode
    & $java -cp "$out;$cp" app.splayer.mobile.PlaybackChecks $flags
    Test-ExitCode
    & $java -cp "$out;$cp" app.splayer.mobile.Alpha12Checks $flags
    Test-ExitCode
    & $java -cp "$out;$cp" app.splayer.mobile.Alpha10Checks
    Test-ExitCode
    & $java -cp "$out;$cp" app.splayer.mobile.Alpha13Checks
    Test-ExitCode
} else {
    Write-Output 'For additional JVM protocol checks, specify -PlatformJar and -JsonJar.'
}
