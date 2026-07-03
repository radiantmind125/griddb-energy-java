# Loads .env and runs a main class. Requires Java 17+ and Maven on PATH.
#   .\run.ps1 LoadData     # load the CSV into GridDB (run once)
#   .\run.ps1              # EnergyCharts (default): generate the charts
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

if (Test-Path .env) {
    Get-Content .env | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith('#') -and $line.Contains('=')) {
            $i = $line.IndexOf('=')
            Set-Item -Path ("Env:" + $line.Substring(0, $i).Trim()) -Value $line.Substring($i + 1)
        }
    }
}

$cls = if ($args.Count -gt 0) { $args[0] } else { "EnergyCharts" }
mvn -q compile exec:java "-Dexec.mainClass=com.example.energy.$cls"
