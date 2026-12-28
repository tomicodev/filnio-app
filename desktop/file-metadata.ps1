# Metadata only. Ask the same Google Drive overlay handlers that Explorer uses.
$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[Text.Encoding]::UTF8
$dir=[IO.DirectoryInfo]::new($env:FILNIO_LIST_PATH)
$handlers=@{}
if ($env:FILNIO_PROVIDER -eq 'google') {
  try {
    Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
[ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown), Guid("0C6C4200-C589-11D0-999A-00C04FD655E1")]
interface IFileOverlay {
  [PreserveSig] int IsMemberOf([MarshalAs(UnmanagedType.LPWStr)] string path, uint attributes);
}
public sealed class ShellOverlay {
  readonly IFileOverlay overlay;
  public ShellOverlay(string id) {
    overlay = (IFileOverlay)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid(id), true));
  }
  public bool Matches(string path,int flags) { return overlay.IsMemberOf(path,(uint)flags)==0; }
}
'@
    $ids=@{
      online='A8E52322-8734-481D-A7E2-27B309EF8D56'
      excluded='51EF1569-67EE-4AD6-9646-E726C3FFC8A2'
      keep='CFE8B367-77A7-41D7-9C90-75D16D7DC6B6'
      busy='C973DA94-CBDF-4E77-81D1-E5B794FBD146'
    }
    foreach($key in $ids.Keys){
      try { $handlers[$key]=[ShellOverlay]::new($ids[$key]) } catch {}
    }
  } catch {}
}
$shellDir=$null
if (!$handlers.Count) {
  try { $shell=New-Object -ComObject Shell.Application; $shellDir=$shell.Namespace($dir.FullName) } catch {}
}
$items=foreach($item in $dir.EnumerateFileSystemInfos()){
  $flags=[int]$item.Attributes
  $overlay='';$sync='';$status=$null
  if ($handlers.Count) {
    try {
      if ($handlers.online -and $handlers.online.Matches($item.FullName,$flags)) { $overlay='online' }
      elseif ($handlers.keep -and $handlers.keep.Matches($item.FullName,$flags)) { $overlay='keep' }
      if ($handlers.busy -and $handlers.busy.Matches($item.FullName,$flags)) { $sync='syncing' }
      elseif ($handlers.excluded -and $handlers.excluded.Matches($item.FullName,$flags)) { $sync='excluded' }
    } catch {}
  } elseif ($shellDir) {
    try {
      $obj=$shellDir.ParseName($item.Name)
      $value=$obj.ExtendedProperty('System.SyncTransferStatus')
      if ($value -is [int] -or $value -is [uint32]) { $status=$value }
      $bits=$obj.ExtendedProperty('System.FilePlaceholderStatus')
      if (($bits -is [int] -or $bits -is [uint32]) -and ($bits -band 8) -and ($bits -band 2)) { $overlay='resident' }
    } catch {}
  }
  [pscustomobject]@{name=$item.Name;flags=$flags;overlay=$overlay;sync=$sync;status=$status}
}
ConvertTo-Json -InputObject @($items) -Compress
