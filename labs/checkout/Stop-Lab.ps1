[CmdletBinding()]
param()
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Lifecycle.ps1')
$runtimeDirectory=Join-Path $PSScriptRoot '.runtime'
$ownedFile=Join-Path $runtimeDirectory 'processes.json'
if(-not(Test-Path -LiteralPath $ownedFile)){Write-Output 'Chưa có tiến trình do lab ghi nhận.';return}
$records=@(Get-Content -LiteralPath $ownedFile -Raw | ConvertFrom-Json)
$gatewayRecord=$records|Where-Object name -eq 'gateway'|Select-Object -First 1
$gatewayListener=Get-NetTCPConnection -State Listen -LocalAddress '127.0.0.2' -LocalPort 15174 -ErrorAction SilentlyContinue|Select-Object -First 1
if($gatewayListener){
    $info=Get-CimInstance Win32_Process -Filter "ProcessId = $($gatewayListener.OwningProcess)"
    if(-not(Test-LabProcessIdentity $gatewayRecord $info)){throw 'Gateway chưa được xác minh; không gửi token hoặc dừng process đó.'}
    $settings=Get-Content -LiteralPath (Join-Path $runtimeDirectory 'config.json') -Raw|ConvertFrom-Json
    try{
        Invoke-RestMethod -Uri 'http://127.0.0.2:15174/__lab/api/shutdown' -Method Post -ContentType 'application/json' -Body '{}' -Headers @{Origin='http://127.0.0.2:15174';'X-Lab-Control'=$settings.controlToken} -TimeoutSec 15|Out-Null
        Start-Sleep -Milliseconds 500
    }catch{throw 'Gateway chưa dừng an toàn; đợi ca đang chạy hoàn tất rồi thử lại.'}
}
function Stop-Verified($record) {
    $info=Get-CimInstance Win32_Process -Filter "ProcessId = $([int]$record.pid)" -ErrorAction SilentlyContinue
    if(-not $info){return}
    if(-not(Test-LabProcessIdentity $record $info)){Write-Warning "PID đã đổi chủ: giữ nguyên $($record.name).";return}
    # Chỉ xét con sau khi cha khớp đầy đủ PID, thời điểm tạo và command line.
    $candidates=@(Get-CimInstance Win32_Process -Filter "ParentProcessId = $([int]$record.pid)" -ErrorAction SilentlyContinue)
    foreach($child in @(Get-LabOwnedChildRecords $record $info $candidates)){
        $current=Get-CimInstance Win32_Process -Filter "ProcessId = $([int]$child.pid)" -ErrorAction SilentlyContinue
        if(Test-LabProcessIdentity $child $current){Stop-Process -Id ([int]$child.pid);Wait-Process -Id ([int]$child.pid) -Timeout 10 -ErrorAction SilentlyContinue}
    }
    $current=Get-CimInstance Win32_Process -Filter "ProcessId = $([int]$record.pid)" -ErrorAction SilentlyContinue
    if(Test-LabProcessIdentity $record $current){Stop-Process -Id ([int]$record.pid);Wait-Process -Id ([int]$record.pid) -Timeout 10 -ErrorAction SilentlyContinue;Write-Output "Stopped lab $($record.name)."}
    if($record.PSObject.Properties['launcherIdentity'] -and $record.launcherIdentity){Stop-Verified $record.launcherIdentity}
}
foreach($record in ($records|Sort-Object @{Expression={if($_.name -eq 'gateway'){0}elseif($_.name -eq 'frontend'){1}else{2}}})){Stop-Verified $record}
$remaining=Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue|Where-Object {$_.LocalAddress -eq '127.0.0.2' -and $_.LocalPort -in 15174,15175,18081}
if($remaining){throw 'Còn listener chưa được xác minh; giữ nguyên thay vì dừng nhầm. Xem owner journal.'}
Write-Output 'Lab đã dừng. DB, lịch sử batch và preview cũ được giữ nguyên.'
