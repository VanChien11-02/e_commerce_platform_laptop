function New-LabProcessIdentity([string]$name,$processInfo,[string]$marker,[int]$port) {
    if(-not $processInfo.CommandLine -or -not $processInfo.CommandLine.Contains($marker)){throw 'Command không có marker lab.'}
    if($name -eq 'frontend' -and ($processInfo.CommandLine -notmatch '--host\s+127\.0\.0\.2(?:\s|$)' -or $processInfo.CommandLine -notmatch '--port\s+15175(?:\s|$)')){throw 'Frontend phải bind đúng host/port lab.'}
    return [PSCustomObject]@{name=$name;pid=[int]$processInfo.ProcessId;marker=$marker;port=$port;createdAt=([datetime]$processInfo.CreationDate).ToUniversalTime().Ticks.ToString();commandLine=[string]$processInfo.CommandLine}
}
function Test-LabProcessIdentity($record,$processInfo) {
    if(-not $record -or -not $processInfo -or -not $record.createdAt -or -not $record.commandLine){return $false}
    if([int]$record.pid -ne [int]$processInfo.ProcessId -or $record.commandLine -cne [string]$processInfo.CommandLine){return $false}
    if($record.createdAt -cne ([datetime]$processInfo.CreationDate).ToUniversalTime().Ticks.ToString()){return $false}
    if($record.name -eq 'frontend' -and ($processInfo.CommandLine -notmatch '--host\s+127\.0\.0\.2(?:\s|$)' -or $processInfo.CommandLine -notmatch '--port\s+15175(?:\s|$)')){return $false}
    return $processInfo.CommandLine.Contains([string]$record.marker)
}
function Merge-LabProcessRecords($records,$record) {
    return @(@($records) | Where-Object {$_.name -ne $record.name}) + @($record)
}
function Get-LabOwnedChildRecords($record,$parent,$candidates) {
    if(-not(Test-LabProcessIdentity $record $parent)){return @()}
    foreach($child in @($candidates)){
        if($child -and $child.ParentProcessId -eq $record.pid -and $child.CommandLine -and $child.CommandLine.Contains([string]$record.marker) -and ([datetime]$child.CreationDate).ToUniversalTime().Ticks -ge [long]$record.createdAt){
            New-LabProcessIdentity $record.name $child $record.marker $record.port
        }
    }
}
function Write-LabProcessJournal([string]$file,$records) {
    $temporary=Join-Path (Split-Path -Parent $file) ('processes.'+[guid]::NewGuid().ToString('N')+'.json')
    [System.IO.File]::WriteAllText($temporary,($records|ConvertTo-Json -Depth 8),[System.Text.UTF8Encoding]::new($false))
    Move-Item -LiteralPath $temporary -Destination $file -Force
}
