param(
  [Parameter(Mandatory = $true)][string]$AdbPath,
  [Parameter(Mandatory = $true)][string]$Receipt,
  [ValidateSet('Download', 'Preview')][string]$Action = 'Download',
  [string]$Device = ''
)
$ErrorActionPreference = 'Stop'
$deviceArgs = if ($Device) { @('-s', $Device) } else { @() }
# Run with a local test rider signed in and Payments open. For Download, first
# choose a dedicated test folder with one manual download. Copies are retained.
function Read-ReceiptScreen {
  $dumpOutput = (& $AdbPath @deviceArgs shell uiautomator dump /sdcard/fleetech-receipt-check.xml 2>&1 | Out-String)
  # Native activity transitions can temporarily have no accessibility root.
  # Poll for readiness instead of reading an XML file left by a previous screen.
  if ($dumpOutput -match 'null root node') { return $null }
  if ($LASTEXITCODE -ne 0 -or $dumpOutput -notmatch 'dumped to:') { throw 'Could not inspect a fresh Android screen' }
  [xml](& $AdbPath @deviceArgs shell cat /sdcard/fleetech-receipt-check.xml)
}
$screen = Read-ReceiptScreen
if (-not $screen) { throw 'Wait for Payments to finish opening before running this check' }
$button = $screen.SelectNodes('//node') | Where-Object { $_.'content-desc' -eq "$Action receipt $Receipt" } | Select-Object -First 1
if (-not $button) { throw 'Open Payments with the expected test receipt visible before running this check' }
$bounds = [regex]::Matches($button.bounds, '\d+') | ForEach-Object { [int]$_.Value }
& $AdbPath @deviceArgs shell input tap ([int](($bounds[0] + $bounds[2]) / 2)) ([int](($bounds[1] + $bounds[3]) / 2))
$deadline = [DateTime]::UtcNow.AddSeconds(30)
do {
  $screen = Read-ReceiptScreen
  if (-not $screen) { continue }
  $success = if ($Action -eq 'Preview') {
    # Canvas is exposed by Android as an image inside the embedded WebView.
    # The native loading label disappears only after PDF.js finishes rendering.
    if (-not $screen.SelectSingleNode('//node[@text="Loading receipt…"]')) {
      $screen.SelectSingleNode('//node[@class="android.webkit.WebView"]//node[@class="android.widget.Image"]')
    }
  } else {
    $screen.SelectNodes('//node') | Where-Object { $_.text -match '^Saved .+\.pdf to your selected folder\.$' } | Select-Object -First 1
  }
  if ($success) { break }
  if ($Action -eq 'Download' -and $screen.SelectSingleNode('//node[@text="USE THIS FOLDER"]')) {
    throw 'Choose a dedicated receipt-test folder with a manual Download before running this check'
  }
  if ($Action -eq 'Download' -and $screen.SelectSingleNode('//node[@text="Sharing 1 file"]')) {
    throw 'Download incorrectly opened the share menu'
  }
  $failure = $screen.SelectNodes('//node') | Where-Object { $_.text -match 'could not|unavailable|undefined is not a function|session changed' }
  if ($failure) { throw "Receipt $Action failed before the PDF opened" }
} while ([DateTime]::UtcNow -lt $deadline)
if (-not $success) { throw "The PDF $Action flow did not complete within 30 seconds" }
if ($Action -eq 'Preview') {
  if (-not $screen.SelectSingleNode('//node[@text="Close preview"]')) { throw 'Preview left the app modal' }
  & $AdbPath @deviceArgs shell input keyevent 4
}
"PASS receipt $Action completed without opening a share menu."
