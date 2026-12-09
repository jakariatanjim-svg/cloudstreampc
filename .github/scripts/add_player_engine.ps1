# Puts libmpv, and the licences that come with it, inside the app image.
#
# The release is pinned on purpose: the engine written into the install has to be the
# one the licence notes name, and two builds of the same commit should not differ.
param(
    [string]$Release = '20261209'
)

$ErrorActionPreference = 'Stop'

$headers = @{ Authorization = "Bearer $env:GITHUB_TOKEN"; 'User-Agent' = 'cloudstreampc' }
$info = Invoke-RestMethod -Headers $headers `
    -Uri "https://api.github.com/repos/shinchiro/mpv-winbuild-cmake/releases/tags/$Release"

$asset = $info.assets | Where-Object { $_.name -like 'mpv-dev-x86_64-*.7z' } | Select-Object -First 1
if (-not $asset) { throw "Release $Release has no mpv dev archive." }

Invoke-WebRequest -Uri $asset.browser_download_url -OutFile mpv-dev.7z
7z x mpv-dev.7z -ompv-dev -y | Out-Null

$dll = Get-ChildItem -Path mpv-dev -Recurse -Filter libmpv-2.dll | Select-Object -First 1
if (-not $dll) { throw 'libmpv-2.dll is not in the archive.' }

$engine = 'desktopApp/build/compose/binaries/main/app/CloudStream/mpv'
New-Item -ItemType Directory -Force -Path $engine | Out-Null
Copy-Item $dll.FullName $engine

# mpv and FFmpeg are GPL software, so their licences and notices travel with them.
$raw = 'https://raw.githubusercontent.com'
Invoke-WebRequest "$raw/mpv-player/mpv/master/LICENSE.GPL" -OutFile "$engine/LICENSE-mpv.txt"
Invoke-WebRequest "$raw/mpv-player/mpv/master/Copyright" -OutFile "$engine/COPYRIGHT-mpv.txt"
Invoke-WebRequest "$raw/FFmpeg/FFmpeg/master/COPYING.GPLv2" -OutFile "$engine/LICENSE-ffmpeg.txt"

@(
    "mpv $Release",
    'Licence: GPLv2 or later. See LICENSE-mpv.txt, COPYRIGHT-mpv.txt and LICENSE-ffmpeg.txt.',
    'Source: https://github.com/mpv-player/mpv',
    'Source: https://github.com/FFmpeg/FFmpeg',
    "Build: https://github.com/shinchiro/mpv-winbuild-cmake/releases/tag/$Release"
) | Out-File -Encoding utf8 "$engine/ENGINE.txt"

Remove-Item mpv-dev.7z, mpv-dev -Recurse -Force
Write-Output "Player engine $Release added to the app image."
