$ErrorActionPreference = "Stop"

# Automatically load environment variables from .env
# Priority: root .env first, then backend .env
$envCandidates = @(
    "$PSScriptRoot\..\.env",
    "$PSScriptRoot\.env"
)

foreach ($envFile in $envCandidates) {
    if (Test-Path $envFile) {
        Get-Content $envFile | ForEach-Object {
            $line = $_.Trim()
            if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
                $parts = $line.Split("=", 2)
                $name = $parts[0].Trim()
                $value = $parts[1].Trim()
                # Always sync into current process environment
                [Environment]::SetEnvironmentVariable($name, $value, "Process")
            }
        }
    }
}

$mvnCmd = Get-Command mvn -ErrorAction SilentlyContinue
if ($mvnCmd) {
    & $mvnCmd.Source @args
    exit $LASTEXITCODE
}

$installedPaths = @(
    "C:\Program Files\apache-maven-3.9.11\bin\mvn.cmd",
    "C:\Program Files\apache-maven-3.9.9\bin\mvn.cmd",
    "C:\Program Files\apache-maven\bin\mvn.cmd",
    "C:\ProgramData\chocolatey\bin\mvn.cmd"
)

foreach ($path in $installedPaths) {
    if (Test-Path $path) {
        & $path @args
        exit $LASTEXITCODE
    }
}

Write-Error "Maven could not be found. Please ensure Maven is installed and available on PATH."
exit 1
