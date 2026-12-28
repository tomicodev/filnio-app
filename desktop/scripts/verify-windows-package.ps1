[CmdletBinding()]
param(
    [string]$OutputDirectory = (Join-Path $PSScriptRoot '..\release'),
    [switch]$PrivatePreview,
    [string]$SevenZip
)
$ErrorActionPreference = 'Stop'
$version = (Get-Content (Join-Path $PSScriptRoot '..\package.json') -Raw | ConvertFrom-Json).version
$portable = Get-Item -LiteralPath (Join-Path $OutputDirectory "FILNIO $version.exe")
$unpacked = Join-Path $OutputDirectory 'win-unpacked'
$inner = Get-Item -LiteralPath (Join-Path $unpacked 'FILNIO.exe')
if ($inner.VersionInfo.FileVersion -ne $version) { throw 'Unexpected application version.' }

if (!$PrivatePreview) {
    $outerSign = Get-AuthenticodeSignature -LiteralPath $portable.FullName
    $innerSign = Get-AuthenticodeSignature -LiteralPath $inner.FullName
    if ($outerSign.Status -ne 'Valid' -or $innerSign.Status -ne 'Valid') {
        throw 'Valid Authenticode signatures required on the portable EXE and embedded FILNIO.exe.'
    }
    if ($outerSign.SignerCertificate.Thumbprint -ne $innerSign.SignerCertificate.Thumbprint) {
        throw 'The portable launcher and embedded application have different signers.'
    }
}

Push-Location (Join-Path $PSScriptRoot '..')
try {
    node -e "const a=require('@electron/asar'),fs=require('node:fs'),p=process.argv[1],pkg=require('./package.json');if(JSON.parse(a.extractFile(p,'package.json')).version!==pkg.version)throw Error('Stale package version');for(const f of [...pkg.build.files.filter(x=>!x.includes('*')&&x!=='package.json'&&x!=='managed-storage.ps1'),'public/app.js','public/index.html','public/styles.css','public/library.css','public/favorites.css','public/favorites.js'])if(!a.extractFile(p,f).equals(fs.readFileSync(f)))throw Error('Stale packaged source: '+f)" (Join-Path $unpacked 'resources\app.asar')
    if ($LASTEXITCODE) { throw 'Packaged source mismatch.' }
    $helper = Join-Path $unpacked 'resources\app.asar.unpacked\managed-storage.ps1'
    if ((Get-FileHash -LiteralPath $helper).Hash -ne (Get-FileHash -LiteralPath 'managed-storage.ps1').Hash) {
        throw 'Stale managed storage script.'
    }
    if ($SevenZip) {
        $check = Join-Path ([IO.Path]::GetTempPath()) ("filnio-package-" + [guid]::NewGuid().ToString('N'))
        [void][IO.Directory]::CreateDirectory($check)
        try {
            $members = @('FILNIO.exe', 'resources\app.asar', 'resources\app.asar.unpacked\managed-storage.ps1')
            & $SevenZip x '-t7z' '-y' "-o$check" $portable.FullName @members | Out-Null
            if ($LASTEXITCODE) { throw 'Could not extract the portable payload.' }
            foreach ($member in $members) {
                $original = Get-FileHash -LiteralPath (Join-Path $unpacked $member)
                $embedded = Get-FileHash -LiteralPath (Join-Path $check $member)
                if ($original.Hash -ne $embedded.Hash) { throw "Portable payload mismatch: $member" }
            }
        } finally {
            $resolved = (Resolve-Path -LiteralPath $check).Path
            if ((Split-Path $resolved -Parent) -ne ([IO.Path]::GetTempPath()).TrimEnd('\') -or
                (Split-Path $resolved -Leaf) -notmatch '^filnio-package-[0-9a-f]{32}$') {
                throw 'Unexpected verification directory.'
            }
            Remove-Item -LiteralPath $resolved -Recurse -Force
        }
    }
    $digest = (Get-FileHash -LiteralPath $portable.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    $mode = if ($PrivatePreview) { 'private QA only' } else { 'Authenticode verified' }
    Write-Output "$($portable.Name) ($mode) $digest"
} finally {
    Pop-Location
}
