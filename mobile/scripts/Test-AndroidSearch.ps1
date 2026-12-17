param(
  [Parameter(Mandatory)][string]$AdbPath,
  [Parameter(Mandatory)][string]$AppUrl,
  [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9]+$')][string]$Query,
  [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9]+$')][string]$ExpectedId,
  [string]$Serial = 'emulator-5554'
)
$ErrorActionPreference = 'Stop'
function Read-AppUi {
  & $AdbPath -s $Serial shell uiautomator dump /sdcard/fleetech-search-test.xml | Out-Null
  if ($LASTEXITCODE -ne 0) { throw 'Could not inspect the emulator.' }
  [xml]$document = & $AdbPath -s $Serial shell cat /sdcard/fleetech-search-test.xml
  return $document
}
function Tap-Node($Node) {
  $bounds = [regex]::Matches($Node.bounds, '\d+') | ForEach-Object { [int]$_.Value }
  & $AdbPath -s $Serial shell input tap ([int](($bounds[0] + $bounds[2]) / 2)) ([int](($bounds[1] + $bounds[3]) / 2))
}
# Requires an already signed-in local staff session. This test only reads vehicles.
& $AdbPath -s $Serial shell am start -a android.intent.action.VIEW -d $AppUrl | Out-Null
for ($attempt = 0; $attempt -lt 10; $attempt++) {
  $ui = Read-AppUi
  $field = $ui.SelectSingleNode('//node[@content-desc="Search vehicles"]')
  if ($field) { break }
  Start-Sleep -Milliseconds 200
}
if (-not $field) { throw 'Open the staff vehicle list with a signed-in local test account.' }
Tap-Node $field
$ui = Read-AppUi
if ($ui.SelectNodes('//node') | Where-Object { $_.text -match 'Try out your stylus' }) {
  throw 'Dismiss the Android handwriting tutorial or select the standard keyboard before running this test.'
}
& $AdbPath -s $Serial shell input text $Query
for ($attempt = 0; $attempt -lt 10; $attempt++) {
  $ui = Read-AppUi
  $field = $ui.SelectSingleNode('//node[@content-desc="Search vehicles"]')
  if ($field.text -eq $Query) { break }
  Start-Sleep -Milliseconds 200
}
if ($field.text -ne $Query) { throw 'Native search did not retain the entered query.' }
& $AdbPath -s $Serial shell input keyevent 66
for ($attempt = 0; $attempt -lt 10; $attempt++) {
  $ui = Read-AppUi
  $record = $ui.SelectSingleNode("//node[starts-with(@content-desc,'$ExpectedId,')]")
  $singleResult = $ui.SelectNodes('//node') | Where-Object { $_.text -match '^1 vehicles · Page 1 of 1$' }
  if ($record -and $singleResult) { break }
  Start-Sleep -Milliseconds 200
}
if (-not $record -or -not $singleResult) { throw 'Search did not return the expected single vehicle.' }
Write-Output 'PASS: native typing, debounced API search and server pagination agree.'
