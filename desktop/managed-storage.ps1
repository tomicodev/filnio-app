param([Parameter(Mandatory)][string]$ConfigFile)
$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)
[Console]::InputEncoding=[Text.UTF8Encoding]::new($false)
try {
  $c=Get-Content -LiteralPath $ConfigFile -Raw -Encoding UTF8 | ConvertFrom-Json
  if ($c.endpoint -notmatch '^http://127\.0\.0\.1:\d+$') {throw 'Invalid loopback endpoint'}
  $request=[Console]::In.ReadToEnd() | ConvertFrom-Json
  if ($request.action -notin @('snapshot','refresh','pin','unpin','evict','pin-folder','unpin-folder')) {throw 'Unsupported action'}
  $credential=Import-Clixml -LiteralPath $c.credentialFile
  $auth=[Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($credential.UserName+':'+$credential.GetNetworkCredential().Password))
  function Invoke-Control([string]$Method,[hashtable]$Body) {
    $Body.fs=$c.remote
    $json=$Body|ConvertTo-Json -Compress
    $response=Invoke-WebRequest -UseBasicParsing -Uri ($c.endpoint+'/'+$Method) -Method Post -Headers @{Authorization='Basic '+$auth} -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($json)) -TimeoutSec 30
    # Windows PowerShell 5.1 otherwise decodes JSON without charset as Latin-1.
    [Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray()) | ConvertFrom-Json
  }
  if ($request.action -eq 'snapshot') {
    @{managed=(Invoke-Control 'filnio/status' @{});stats=(Invoke-Control 'vfs/stats' @{})}|ConvertTo-Json -Depth 12 -Compress
  } elseif ($request.action -eq 'refresh') {
    $params=@{}
    if ($request.name) {$params.dir=[string]$request.name}
    Invoke-Control 'vfs/refresh' $params | ConvertTo-Json -Depth 12 -Compress
  } else {
    Invoke-Control ('filnio/'+$request.action) @{name=[string]$request.name}|ConvertTo-Json -Depth 12 -Compress
  }
} catch {
  # Only return the engine's controlled error text; never credentials or headers.
  $message='Storage engine unavailable. Check the connection and engine status.'
  if ($_.ErrorDetails.Message) {
    try {$remote=$_.ErrorDetails.Message|ConvertFrom-Json;if($remote.error){$message=[string]$remote.error}}catch{}
  }
  @{error=$message}|ConvertTo-Json -Compress
}
