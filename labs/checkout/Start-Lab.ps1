[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$labDirectory = $PSScriptRoot
. (Join-Path $labDirectory 'Lifecycle.ps1')
$repositoryDirectory = (Resolve-Path (Join-Path $labDirectory '../..')).Path
$runtimeDirectory = Join-Path $labDirectory '.runtime'
New-Item -ItemType Directory -Force -Path $runtimeDirectory | Out-Null
if (-not (Test-Path -LiteralPath (Join-Path $labDirectory 'node_modules/pg'))) {
    Push-Location $labDirectory
    try { & npm.cmd install --no-fund --no-audit; if ($LASTEXITCODE -ne 0) { throw 'Cài dependency lab thất bại.' } }
    finally { Pop-Location }
}
$nodeExecutable = (Get-Command node -ErrorAction Stop).Source
& $nodeExecutable (Join-Path $labDirectory 'src/cli.mjs') init
if ($LASTEXITCODE -ne 0) { throw 'DB lab chưa sẵn sàng. Kiểm tra PostgreSQL và .env của lab.' }
$settings = Get-Content -LiteralPath (Join-Path $runtimeDirectory 'config.json') -Raw | ConvertFrom-Json
$ownedFile = Join-Path $runtimeDirectory 'processes.json'
$script:records = @()
if (Test-Path -LiteralPath $ownedFile) { $script:records = @(Get-Content -LiteralPath $ownedFile -Raw | ConvertFrom-Json) }
function Persist-Record($record) {
    $script:records=@(Merge-LabProcessRecords $script:records $record)
    Write-LabProcessJournal $ownedFile $script:records
}
function Get-OwnedListener([string]$name,[int]$port, [string]$commandMarker) {
    $listener = Get-NetTCPConnection -State Listen -LocalAddress '127.0.0.2' -LocalPort $port -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $listener) { return $null }
    $processInfo = Get-CimInstance Win32_Process -Filter "ProcessId = $($listener.OwningProcess)"
    $record = $script:records | Where-Object { $_.name -eq $name -and $_.marker -eq $commandMarker } | Select-Object -First 1
    if (-not $record) { throw "Port $port đang có tiến trình khác. Lab không dừng tiến trình đó." }
    return Resolve-OwnedRecord $record $processInfo
}
function Resolve-OwnedRecord($record,$processInfo) {
    if(Test-LabProcessIdentity $record $processInfo){return $record}
    $parent=Get-CimInstance Win32_Process -Filter "ProcessId = $([int]$record.pid)" -ErrorAction SilentlyContinue
    $children=@(Get-LabOwnedChildRecords $record $parent @($processInfo))
    if($children.Count -ne 1){throw 'Không xác minh được listener lab; không nhận quyền sở hữu process.'}
    $actual=$children[0]
    $actual|Add-Member -NotePropertyName launcherIdentity -NotePropertyValue $record
    return $actual
}
function Start-Owned([string]$name,[string]$executable,[string[]]$arguments,[string]$workingDirectory,[int]$port,[string]$marker) {
    $existing = Get-OwnedListener $name $port $marker
    if ($existing) { Persist-Record $existing; return $existing }
    $started = Start-Process -FilePath $executable -ArgumentList $arguments -WorkingDirectory $workingDirectory -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runtimeDirectory "$name.stdout.log") -RedirectStandardError (Join-Path $runtimeDirectory "$name.stderr.log")
    $info=Get-CimInstance Win32_Process -Filter "ProcessId = $($started.Id)"
    $record=New-LabProcessIdentity $name $info $marker $port
    Persist-Record $record
    return $record
}
function Wait-OwnedHttp($record,[string]$url,[int]$seconds=75) {
    $deadline=(Get-Date).AddSeconds($seconds)
    while((Get-Date) -lt $deadline) {
        try {
            $reply=Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 2
            if($reply.StatusCode -eq 200){
                $listener=Get-NetTCPConnection -State Listen -LocalAddress '127.0.0.2' -LocalPort $record.port -ErrorAction Stop|Select-Object -First 1
                $info=Get-CimInstance Win32_Process -Filter "ProcessId = $($listener.OwningProcess)"
                $actual=Resolve-OwnedRecord $record $info
                Persist-Record $actual
                return
            }
        } catch { }
        Start-Sleep -Milliseconds 400
    }
    throw "Không khởi động được $url. Owner journal vẫn giữ các helper. Xem .runtime/*.log; không chia sẻ config chứa mật khẩu."
}
$jarSource=Join-Path $repositoryDirectory 'backend/target/laptop-store-0.1.0-SNAPSHOT.jar'
$jarSnapshot=Join-Path $runtimeDirectory 'backend.jar'
if (-not (Get-OwnedListener 'backend' 18081 $jarSnapshot)) {
    if (-not (Test-Path -LiteralPath $jarSource)) {
        Push-Location (Join-Path $repositoryDirectory 'backend')
        try { & ./mvnw.cmd -B -ntp '-DskipTests' package; if($LASTEXITCODE -ne 0){throw 'Build backend thất bại.'} } finally {Pop-Location}
    }
    Copy-Item -LiteralPath $jarSource -Destination $jarSnapshot -Force
}
$childEnvironment=@{
    DB_URL=$settings.dbUrl;DB_USERNAME=$settings.dbUser;DB_PASSWORD=$settings.dbPassword
    SERVER_ADDRESS='127.0.0.2';SERVER_PORT='18081';SPRING_PROFILES_ACTIVE='dev,demo'
    DELIVERY_PROVIDER='FIXTURE'
    JWT_PRIVATE_KEY_PATH='';JWT_PUBLIC_KEY_PATH='';API_DOCS_ENABLED='true';MAIL_ENABLED='false'
    DEMO_ADMIN_PASSWORD=$settings.demoPasswords.admin;DEMO_CUSTOMER_A_PASSWORD=$settings.demoPasswords.customerA;DEMO_CUSTOMER_B_PASSWORD=$settings.demoPasswords.customerB
    VITE_REAL_MODULES='auth,user,cart,voucher,checkout,order,payment';API_TARGET='http://127.0.0.2:18081'
}
$savedEnvironment=@{}
foreach($key in $childEnvironment.Keys){$savedEnvironment[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
try{
    foreach($key in $childEnvironment.Keys){[Environment]::SetEnvironmentVariable($key,[string]$childEnvironment[$key],'Process')}
    $backendRecord=Start-Owned 'backend' (Get-Command java).Source @('-jar',('"'+$jarSnapshot+'"')) (Join-Path $repositoryDirectory 'backend') 18081 $jarSnapshot
    Wait-OwnedHttp $backendRecord 'http://127.0.0.2:18081/api/v1/health'
    $viteScript=Join-Path $repositoryDirectory 'frontend/node_modules/vite/bin/vite.js'
    if(-not (Test-Path -LiteralPath $viteScript)){throw 'Chạy npm install trong frontend trước.'}
    $frontendRecord=Start-Owned 'frontend' $nodeExecutable @(('"'+$viteScript+'"'),'--host','127.0.0.2','--port','15175','--strictPort') (Join-Path $repositoryDirectory 'frontend') 15175 $viteScript
    Wait-OwnedHttp $frontendRecord 'http://127.0.0.2:15175/'
    $serverScript=Join-Path $labDirectory 'src/server.mjs'
    $gatewayRecord=Start-Owned 'gateway' $nodeExecutable @(('"'+$serverScript+'"')) $labDirectory 15174 $serverScript
    Wait-OwnedHttp $gatewayRecord 'http://127.0.0.2:15174/__lab/'
}finally{
    foreach($key in $childEnvironment.Keys){[Environment]::SetEnvironmentVariable($key,$savedEnvironment[$key],'Process')}
}
Write-Output 'Checkout Lab: http://127.0.0.2:15174/__lab/'
Write-Output 'DB: laptop_store_checkout_lab. Preview cũ 127.0.0.1 không bị thay đổi.'
Write-Output 'Dừng: ./Stop-Lab.ps1. Kiểm chứng: npm run smoke trong labs/checkout.'
