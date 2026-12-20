param([Parameter(Mandatory)][ValidateSet('x64','arm64')][string]$Architecture,
      [Parameter(Mandatory)][string]$OutputDirectory)
$ErrorActionPreference = 'Stop'
git clone https://github.com/mgba-emu/mgba.git "$env:RUNNER_TEMP/mgba"
if ($LASTEXITCODE) { throw 'clone failed' }
git -C "$env:RUNNER_TEMP/mgba" checkout --detach 26b7884bc25a5933960f3cdcd98bac1ae14d42e2
if ($LASTEXITCODE) { throw 'checkout failed' }
$arch = if ($Architecture -eq 'arm64') { 'ARM64' } else { 'x64' }
cmake -S "$env:RUNNER_TEMP/mgba" -B "$env:RUNNER_TEMP/mgba-build" -A $arch "-DCMAKE_POLICY_VERSION_MINIMUM:STRING=3.5" -DBUILD_LIBRETRO=ON -DBUILD_QT=OFF -DBUILD_SDL=OFF -DLIBMGBA_ONLY=ON -DBUILD_GL=OFF -DBUILD_GLES2=OFF -DBUILD_GLES3=OFF
if ($LASTEXITCODE) { throw 'mGBA configure failed' }
cmake --build "$env:RUNNER_TEMP/mgba-build" --config Release --target mgba_libretro
if ($LASTEXITCODE) { throw 'mGBA build failed' }
$gi = "$env:RUNNER_TEMP/gameinput"
Invoke-WebRequest 'https://api.nuget.org/v3-flatcontainer/microsoft.gameinput/4.1.324/microsoft.gameinput.4.1.324.nupkg' -OutFile "$gi.zip"
Expand-Archive "$gi.zip" $gi
Get-ChildItem $gi -Recurse -File | ForEach-Object { Write-Host $_.FullName.Substring($gi.Length) }
$header = @(Get-ChildItem $gi -Recurse -File -Filter GameInput.h | Where-Object { $_.FullName -notmatch '[\\/](xbox|gdk)[\\/]' })
$lib = @(Get-ChildItem $gi -Recurse -File -Filter GameInput.lib | Where-Object { $_.FullName -match "[\\/]$arch[\\/]" -and $_.FullName -notmatch '[\\/](xbox|gdk)[\\/]' })
if ($header.Count -gt 1) {
  $canonical = @($header | Where-Object { $_.DirectoryName -eq (Join-Path $gi 'native/include') })
  if ($canonical.Count -eq 1) { $header = $canonical }
}
if ($lib.Count -gt 1) {
  $canonical = @($lib | Where-Object { $_.DirectoryName -eq (Join-Path $gi "native/lib/$arch").Replace('/','\') })
  if ($canonical.Count -eq 1) { $lib = $canonical }
}
if ($header.Count -ne 1 -or $lib.Count -ne 1) { throw "GameInput SDK layout mismatch: headers=$($header.Count), libraries=$($lib.Count)" }
Write-Host "GameInput header: $($header[0].FullName); library: $($lib[0].FullName)"
cmake -S cartdeck-windows/native -B "$env:RUNNER_TEMP/host-build" -A $arch "-DMGBA_SOURCE=$env:RUNNER_TEMP/mgba" "-DGAMEINPUT_INCLUDE=$($header[0].DirectoryName)" "-DGAMEINPUT_LIBRARY=$($lib[0].FullName)"
if ($LASTEXITCODE) { throw 'host configure failed' }
cmake --build "$env:RUNNER_TEMP/host-build" --config Release
if ($LASTEXITCODE) { throw 'host build failed' }
$pkg = New-Item -ItemType Directory -Force $OutputDirectory
$dll = @(Get-ChildItem "$env:RUNNER_TEMP/mgba-build" -Recurse -Filter mgba_libretro.dll)
if ($dll.Count -ne 1) { throw 'Expected exactly one mGBA DLL' }
Copy-Item $dll[0].FullName $pkg.FullName
Copy-Item "$env:RUNNER_TEMP/host-build/Release/cartdeck-gba-host.exe" $pkg.FullName
foreach ($name in @('GameInputRedist.dll','GameInputRawInputProxy.exe')) {
  $bin = @(Get-ChildItem (Join-Path $gi "native/bin/$arch") -File -Filter $name)
  if ($bin.Count -ne 1) { throw "GameInput runtime missing: $name" }
  Copy-Item $bin[0].FullName $pkg.FullName
}
Copy-Item "$env:RUNNER_TEMP/mgba/LICENSE" "$($pkg.FullName)/MGBA-LICENSE"
python cartdeck-windows/native/make_fixture.py "$env:RUNNER_TEMP/fixture.gba"
if ($LASTEXITCODE) { throw 'fixture generation failed' }
& "$($pkg.FullName)/cartdeck-gba-host.exe" "$($pkg.FullName)/mgba_libretro.dll" "$env:RUNNER_TEMP/fixture.gba" "$env:RUNNER_TEMP/fixture.sav" --smoke
if ($LASTEXITCODE) { throw 'mGBA execution proof failed' }
python cartdeck-windows/native/verify_interactive.py "$($pkg.FullName)/cartdeck-gba-host.exe" "$($pkg.FullName)/mgba_libretro.dll" "$env:RUNNER_TEMP/fixture.gba" "$env:RUNNER_TEMP/interactive-fixture.sav"
if ($LASTEXITCODE) { throw 'mGBA interactive IPC proof failed' }
python cartdeck-windows/native/make_save_fixture.py "$env:RUNNER_TEMP/save-fixture.gba"
if ($LASTEXITCODE) { throw 'save fixture generation failed' }
python cartdeck-windows/native/verify_lifecycle.py "$($pkg.FullName)/cartdeck-gba-host.exe" "$($pkg.FullName)/mgba_libretro.dll" "$env:RUNNER_TEMP/save-fixture.gba" "$env:RUNNER_TEMP/lifecycle-fixture.sav"
if ($LASTEXITCODE) { throw 'mGBA lifecycle proof failed' }

Copy-Item "$gi/LICENSE.txt" "$($pkg.FullName)/GAMEINPUT-LICENSE"
Copy-Item "$gi/NOTICE.txt" "$($pkg.FullName)/GAMEINPUT-NOTICE"
python cartdeck-windows/engines/manifest.py create --directory "$($pkg.FullName)" --arch $Architecture
if ($LASTEXITCODE) { throw 'engine manifest generation failed' }
