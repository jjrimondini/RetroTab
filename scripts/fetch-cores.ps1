# Downloads the libretro cores (arm64-v8a) from the official buildbot into app/src/main/jniLibs,
# and the support files of the PPSSPP core into app/src/main/assets.
$ErrorActionPreference = 'Stop'
$base = 'https://buildbot.libretro.com/nightly/android/latest/arm64-v8a'
$dest = Join-Path $PSScriptRoot '..\app\src\main\jniLibs\arm64-v8a'
New-Item -ItemType Directory -Force $dest | Out-Null
$tmp = Join-Path ([IO.Path]::GetTempPath()) ('retrotab-cores-' + [guid]::NewGuid())
New-Item -ItemType Directory -Force $tmp | Out-Null
$cores = 'mgba_libretro_android.so', 'gambatte_libretro_android.so', 'mupen64plus_next_gles3_libretro_android.so',
    'desmume_libretro_android.so', 'citra_libretro_android.so', 'ppsspp_libretro_android.so'
try {
    foreach ($core in $cores) {
        $zip = Join-Path $tmp "$core.zip"
        Write-Host "Downloading $core ..."
        Invoke-WebRequest -Uri "$base/$core.zip" -OutFile $zip -UseBasicParsing
        Expand-Archive -Path $zip -DestinationPath $tmp -Force
        Copy-Item (Join-Path $tmp $core) (Join-Path $dest "lib$core") -Force
    }
    $assets = Join-Path $PSScriptRoot '..\app\src\main\assets'
    New-Item -ItemType Directory -Force $assets | Out-Null
    Write-Host 'Downloading PPSSPP.zip ...'
    $pspZip = Join-Path $tmp 'PPSSPP.zip'
    Invoke-WebRequest -Uri 'https://buildbot.libretro.com/assets/system/PPSSPP.zip' -OutFile $pspZip -UseBasicParsing
    Copy-Item $pspZip (Join-Path $assets 'PPSSPP.zip') -Force
} finally {
    Remove-Item -Recurse -Force $tmp
}
Get-ChildItem $dest | Format-Table Name, Length
