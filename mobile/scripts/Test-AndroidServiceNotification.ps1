param(
  [Parameter(Mandatory = $true)][string]$AdbPath
)
$ErrorActionPreference = 'Stop'
# Run on Home or Service with a local test rider whose assigned bike has an open job.
# Only opens and dismisses feedback. No ticket is submitted or changed.
function Read-ServiceScreen {
  & $AdbPath shell uiautomator dump /sdcard/fleetech-service-notification-check.xml | Out-Null
  if ($LASTEXITCODE -ne 0) { throw 'Could not inspect the Android screen' }
  [xml](& $AdbPath shell cat /sdcard/fleetech-service-notification-check.xml)
}
function Press-ServiceControl($control) {
  $bounds = [regex]::Matches($control.bounds, '\d+') | ForEach-Object { [int]$_.Value }
  & $AdbPath shell input tap ([int](($bounds[0] + $bounds[2]) / 2)) ([int](($bounds[1] + $bounds[3]) / 2))
  if ($LASTEXITCODE -ne 0) { throw 'Could not tap the Android control' }
}
foreach ($title in @('Raise service ticket', 'Roadside assistance')) {
  $screen = Read-ServiceScreen
  if ($screen.SelectSingleNode('//node[contains(@text,"is still open")]')) {
    throw 'The open-job warning must not remain visible before an action is tapped'
  }
  $button = $screen.SelectNodes('//node') | Where-Object { $_.'content-desc' -eq $title } | Select-Object -First 1
  if (-not $button) { throw "Open Home or Service with $title visible before running this check" }
  Press-ServiceControl $button
  $screen = Read-ServiceScreen
  $message = $screen.SelectSingleNode('//node[contains(@text,"is still open")]')
  $dismiss = $screen.SelectSingleNode('//node[@content-desc="Dismiss"]')
  if (-not $message -or -not $dismiss) { throw "$title did not show a dismissible floating notification" }
  if ($screen.SelectSingleNode('//node[@text="Submit request"]')) { throw 'A blocked action opened the request form' }
  Press-ServiceControl $dismiss
  $screen = Read-ServiceScreen
  if ($screen.SelectSingleNode('//node[contains(@text,"is still open")]')) { throw 'The notification did not dismiss' }
  "PASS $title shows floating feedback on tap and dismisses without opening a form."
}
