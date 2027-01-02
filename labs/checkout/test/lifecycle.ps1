$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot '../Lifecycle.ps1')
function Assert-True($condition,[string]$message){if(-not $condition){throw $message}}
$created=[datetime]'2027-01-01T01:00:00Z'
$lab=[PSCustomObject]@{ProcessId=100;CreationDate=$created;CommandLine='node C:\repo\vite.js --host 127.0.0.2 --port 15175 --strictPort'}
$record=New-LabProcessIdentity 'frontend' $lab 'C:\repo\vite.js' 15175
Assert-True (Test-LabProcessIdentity $record $lab) 'Đúng process phải được nhận.'
$reused=[PSCustomObject]@{ProcessId=100;CreationDate=$created.AddSeconds(1);CommandLine=$lab.CommandLine}
Assert-True (-not(Test-LabProcessIdentity $record $reused)) 'PID tái sử dụng không phải process cũ.'
$preview=[PSCustomObject]@{ProcessId=100;CreationDate=$created;CommandLine='node C:\repo\vite.js --host 127.0.0.1 --port 15173 --strictPort'}
Assert-True (-not(Test-LabProcessIdentity $record $preview)) 'Preview .1 phải bị loại dù trùng path và PID.'
$child=[PSCustomObject]@{ProcessId=101;ParentProcessId=100;CreationDate=$created.AddSeconds(1);CommandLine=$lab.CommandLine}
Assert-True (@(Get-LabOwnedChildRecords $record $preview @($child)).Count -eq 0) 'Không được nhận con trước khi cha được xác minh.'
$old=@([PSCustomObject]@{name='backend';pid=1},[PSCustomObject]@{name='frontend';pid=2},[PSCustomObject]@{name='gateway';pid=3})
$merged=@(Merge-LabProcessRecords $old ([PSCustomObject]@{name='backend';pid=4}))
Assert-True ($merged.Count -eq 3) 'Restart backend không được làm mất hai owner record khác.'
Assert-True (($merged|Where-Object name -eq 'frontend').pid -eq 2) 'Frontend record phải giữ khi health backend thất bại.'
Assert-True (($merged|Where-Object name -eq 'gateway').pid -eq 3) 'Gateway record phải giữ khi health backend thất bại.'
$journal=[System.IO.Path]::GetTempFileName()
Write-LabProcessJournal $journal $merged
$saved=@(Get-Content -LiteralPath $journal -Raw|ConvertFrom-Json)
Assert-True ($saved.Count -eq 3) 'Ghi journal nguyên bộ phải giữ đủ helper.'
Assert-True (($saved|Where-Object name -eq 'backend').pid -eq 4) 'Journal phải lưu backend mới.'
Write-Output 'PASS: lifecycle identity rejects PID reuse/preview; owner journal preserves helpers across partial restart.'
