param(
    [string]$EnvFile = ".env",
    [string[]]$AppArgs = @(),
    [switch]$Package,
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"

$projectRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$envPath = Join-Path $projectRoot $EnvFile

if (-not (Test-Path -LiteralPath $envPath)) {
    throw "Environment file not found: $envPath"
}

Get-Content -LiteralPath $envPath | ForEach-Object {
    $line = $_.Trim()
    if ($line.Length -eq 0 -or $line.StartsWith("#")) {
        return
    }

    $separatorIndex = $line.IndexOf("=")
    if ($separatorIndex -lt 1) {
        throw "Invalid .env line: $line"
    }

    $name = $line.Substring(0, $separatorIndex).Trim()
    $value = $line.Substring($separatorIndex + 1).Trim()

    if (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'"))) {
        $value = $value.Substring(1, $value.Length - 2)
    }

    Set-Item -Path "Env:$name" -Value $value
}

Write-Host "Loaded environment from $envPath"
Write-Host "CHAT_MODEL_PROVIDER=$env:CHAT_MODEL_PROVIDER"
Write-Host "DEEPSEEK_BASE_URL=$env:DEEPSEEK_BASE_URL"
Write-Host "DEEPSEEK_MODEL=$env:DEEPSEEK_MODEL"
Write-Host "DEEPSEEK_API_KEY=***"

if ($DryRun) {
    Write-Host "Dry run completed. Spring Boot was not started."
    exit 0
}

Push-Location $projectRoot
try {
    if ($Package) {
        & .\mvnw.cmd package
        if ($LASTEXITCODE -ne 0) {
            exit $LASTEXITCODE
        }

        $jar = Get-ChildItem -LiteralPath "target" -Filter "*.jar" |
                Where-Object { $_.Name -notlike "*-sources.jar" -and $_.Name -notlike "*-javadoc.jar" } |
                Sort-Object LastWriteTime -Descending |
                Select-Object -First 1

        if ($null -eq $jar) {
            throw "No runnable jar found under target"
        }

        & java -jar $jar.FullName @AppArgs
        exit $LASTEXITCODE
    }

    & .\mvnw.cmd spring-boot:run @AppArgs
    exit $LASTEXITCODE
}
finally {
    Pop-Location
}
