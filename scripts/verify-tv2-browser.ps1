param([ValidateSet('All','Qr','Google')][string]$Suite='All')
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
if($env:TEST_DB_URL -ne 'jdbc:postgresql://127.0.0.1:55434/laptop_store_test' -or -not $env:TEST_DB_USERNAME -or -not $env:TEST_DB_PASSWORD){throw 'Set TEST_DB_URL to the dedicated local laptop_store_test on55434, TEST_DB_USERNAME and TEST_DB_PASSWORD. Never use an application database.'}
foreach($dependency in @('frontend/node_modules/vite/bin/vite.js','labs/checkout/node_modules/playwright','labs/checkout/node_modules/pg')){
    if(-not(Test-Path -LiteralPath (Join-Path $repo $dependency))){throw 'Install frontend and labs/checkout dependencies with npm ci before browser acceptance. No lab server is needed.'}
}
foreach($port in @(18082,15176)){if(Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue){throw "Acceptance port $port is occupied; no existing process will be stopped."}}
# Oracle's javapath shim can spawn a separate JVM; own the real executable/PID.
$javaSettings=(& java -XshowSettings:properties -version 2>&1 | Out-String)
if($LASTEXITCODE -ne 0 -or $javaSettings -notmatch '(?m)^\s*java\.home\s*=\s*(.+)\r?$'){throw 'Cannot locate the actual JDK java.home.'}
$javaExecutable=Join-Path $Matches[1].Trim() 'bin/java.exe'
if(-not(Test-Path -LiteralPath $javaExecutable)){throw 'Actual JDK executable is unavailable.'}
$runtime=Join-Path $repo ('backend/target/tv2-browser-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $runtime -Force | Out-Null
$cpFile=Join-Path $runtime 'classpath.txt'
Push-Location (Join-Path $repo 'backend')
try{
    & .\mvnw.cmd test-compile dependency:build-classpath "-Dmdep.outputFile=$cpFile" *> (Join-Path $runtime 'compile.log')
    if($LASTEXITCODE -ne 0){throw "Test compilation failed; see $runtime/compile.log"}
}finally{Pop-Location}
$classpath=(Join-Path $repo 'backend/target/test-classes')+';'+(Join-Path $repo 'backend/target/classes')+';'+(Get-Content -LiteralPath $cpFile -Raw).Trim()
function Start-Owned([string]$Executable,[string[]]$Arguments,[string]$WorkingDirectory,[string]$Label){
    $child=Start-Process -FilePath $Executable -ArgumentList $Arguments -WorkingDirectory $WorkingDirectory -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runDir "$Label.out.log") -RedirectStandardError (Join-Path $runDir "$Label.err.log")
    $identity=Get-CimInstance Win32_Process -Filter "ProcessId=$($child.Id)"
    if(-not $identity){throw "Acceptance $Label exited during startup; inspect the runtime logs."}
    $script:owned+=@{pid=$identity.ProcessId;createdAt=$identity.CreationDate;commandLine=$identity.CommandLine}
    $script:owned | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $runDir 'processes.json')
}
$suites=if($Suite -eq 'All'){@('Qr','Google')}else{@($Suite)}
foreach($current in $suites){
    foreach($port in @(18082,15176)){if(Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue){throw "Acceptance port $port is occupied before $current; refusing to reuse another server."}}
    $runDir=Join-Path $runtime $current;New-Item -ItemType Directory -Path $runDir | Out-Null
    $script:owned=@();$saved=@{}
    $isQr=$current -eq 'Qr';$schema=($(if($isQr){'qr_browser_'}else{'google_browser_'})+[guid]::NewGuid().ToString('N').Substring(0,12))
    $settings=@{schema=$schema;origin='http://127.0.0.3:15176';dbUrl=$env:TEST_DB_URL;dbUser=$env:TEST_DB_USERNAME;dbPassword=$env:TEST_DB_PASSWORD}
    $settings.clockFile=Join-Path $runDir 'clock.txt';$settings.baseTime=[datetime]::UtcNow.Date.AddDays(2).AddHours(3).ToString('yyyy-MM-ddTHH:mm:ssZ')
    $settings.modeFile=Join-Path $runDir 'mode.txt'
    [IO.File]::WriteAllText($settings.clockFile,$settings.baseTime,[Text.UTF8Encoding]::new($false));[IO.File]::WriteAllText($settings.modeFile,'FAR',[Text.UTF8Encoding]::new($false))
    $runtimeFile=Join-Path $runDir 'runtime.json';$settings|ConvertTo-Json|Set-Content -LiteralPath $runtimeFile
    $mainClass=if($isQr){'com.laptopstore.checkout.QrBrowserPreview'}else{'com.laptopstore.checkout.delivery.GoogleBrowserPreview'}
    $javaArgs=Join-Path $runDir 'java.args';[IO.File]::WriteAllText($javaArgs,('-classpath'+[Environment]::NewLine+'"'+$classpath.Replace('\','/')+'"'+[Environment]::NewLine+$mainClass),[Text.UTF8Encoding]::new($false))
    $values=@{QR_PREVIEW_SCHEMA=$schema;QR_PREVIEW_CLOCK_FILE=$settings.clockFile;GOOGLE_PREVIEW_SCHEMA=$schema;GOOGLE_PREVIEW_MODE_FILE=$settings.modeFile;
        TV2_QR_RUNTIME_FILE=$runtimeFile;TV2_GOOGLE_RUNTIME_FILE=$runtimeFile;TV2_BROWSER_RESULT_FILE=(Join-Path $runDir 'result.json');
        TV2_EVIDENCE_DIR=(Join-Path $repo 'docs/tv2-handoff/images');VITE_REAL_MODULES='auth,user,catalog,inventory,cart,voucher,checkout,order,payment,review';
        API_TARGET='http://127.0.0.3:18082';SPRING_PROFILES_ACTIVE='it'}
    try{
        foreach($key in $values.Keys){$saved[$key]=[Environment]::GetEnvironmentVariable($key,'Process');[Environment]::SetEnvironmentVariable($key,[string]$values[$key],'Process')}
        Start-Owned $javaExecutable @('@"'+$javaArgs+'"') (Join-Path $repo 'backend') 'backend'
        Start-Owned (Get-Command node).Source @(('"'+(Join-Path $repo 'frontend/node_modules/vite/bin/vite.js')+'"'),'--host','127.0.0.3','--port','15176','--strictPort') (Join-Path $repo 'frontend') 'frontend'
        $ready=$false
        for($i=0;$i -lt 60;$i++){
            try{
                $listener=Get-NetTCPConnection -State Listen -LocalPort 18082 -ErrorAction SilentlyContinue | Select-Object -First 1
                if($listener -and $listener.OwningProcess -eq $script:owned[0].pid -and (Invoke-RestMethod 'http://127.0.0.3:18082/api/v1/health' -TimeoutSec 1).status -eq 'UP'){$ready=$true;break}
            }catch{}
            Start-Sleep -Milliseconds 500
        }
        if(-not $ready){throw "Acceptance backend failed health check; inspect $runDir"}
        Push-Location $repo
        try{
            $runner=if($isQr){'qr-smoke.mjs'}else{'google-delivery-smoke.mjs'}
            & node (Join-Path $repo "backend/src/test/browser/$runner") *> (Join-Path $runDir 'browser.log')
            if($LASTEXITCODE -ne 0){throw "Browser acceptance failed; inspect $runDir/browser.log"}
            Get-Content -LiteralPath (Join-Path $runDir 'browser.log') -Tail 1
            if($isQr){
                $env:TV2_BROWSER_RESULT_FILE=Join-Path $runDir 'handoff-result.json'
                & node (Join-Path $repo 'backend/src/test/browser/tv2-handoff-smoke.mjs') *> (Join-Path $runDir 'handoff.log')
                if($LASTEXITCODE -ne 0){throw "A32 browser acceptance failed; inspect $runDir/handoff.log"}
                Get-Content -LiteralPath (Join-Path $runDir 'handoff.log') -Tail 1
            }
        }finally{Pop-Location}
    }finally{
        foreach($record in $script:owned){
            $live=Get-CimInstance Win32_Process -Filter "ProcessId=$($record.pid)" -ErrorAction SilentlyContinue
            if(-not $live){continue}
            if($live.CommandLine -ne $record.commandLine -or ([datetime]$live.CreationDate).ToUniversalTime() -ne ([datetime]$record.createdAt).ToUniversalTime() -or $live.Name -notin @('java.exe','node.exe')){Write-Warning 'Process identity changed; left running for manual inspection.';continue}
            Stop-Process -Id $live.ProcessId
            Wait-Process -Id $live.ProcessId -Timeout 5 -ErrorAction SilentlyContinue
        }
        foreach($key in $saved.Keys){[Environment]::SetEnvironmentVariable($key,$saved[$key],'Process')}
    }
}
Write-Output "TV2 browser acceptance passed. Private runtime/logs: $runtime. Test schemas retained; no shared-preview data changed."
