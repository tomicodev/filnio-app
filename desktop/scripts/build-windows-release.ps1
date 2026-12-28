$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    npm.cmd ci --omit=optional
    if ($LASTEXITCODE) { throw 'Dependency installation failed.' }
    npm.cmd run smoke
    if ($LASTEXITCODE) { throw 'Desktop acceptance failed.' }
    & .\node_modules\.bin\electron-builder.cmd --win portable --publish never '-c.forceCodeSigning=true'
    if ($LASTEXITCODE) { throw 'Signed packaging failed.' }
    $version = (Get-Content package.json -Raw | ConvertFrom-Json).version
    $binary = Get-Item -LiteralPath "release/FILNIO $version.exe"
    & (Join-Path $PSScriptRoot 'verify-windows-package.ps1')
    node scripts/accept-packaged.mjs $binary.FullName (Join-Path $PSScriptRoot '..\release\qa-signed')
    if ($LASTEXITCODE) { throw 'Signed application failed packaged acceptance.' }
    $digest = (Get-FileHash -LiteralPath $binary.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    [IO.File]::WriteAllText($binary.FullName + '.sha256', "$digest  $($binary.Name)`n")
} finally {
    Pop-Location
}
