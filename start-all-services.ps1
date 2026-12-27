$ErrorActionPreference = 'Stop'

if (-not (Get-Command sbt -ErrorAction SilentlyContinue)) {
    throw 'SBT not found. Install SBT before starting the services.'
}

if (-not $env:JAVA_HOME) {
    $jdk22Path = Join-Path $env:ProgramFiles 'Java\jdk-22'
    if (Test-Path $jdk22Path) {
        $env:JAVA_HOME = $jdk22Path
        $env:Path = "$env:JAVA_HOME\bin;$env:Path"
    }
}

if (-not $env:SOA_DB_USERNAME) {
    $username = Read-Host 'SQL Server username [sa]'
    $env:SOA_DB_USERNAME = if ([string]::IsNullOrWhiteSpace($username)) { 'sa' } else { $username }
}

if (-not $env:SOA_DB_PASSWORD) {
    $securePassword = Read-Host 'SQL Server password' -AsSecureString
    $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
    try {
        $env:SOA_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer)
    }
    finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer)
    }
}

if (-not $env:SOA_JWT_SECRET) {
    $env:SOA_JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
}

$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$services = @(
    @{ Name = 'AuthService'; Directory = 'authservice'; Port = 9000 },
    @{ Name = 'ProductService'; Directory = 'productservice'; Port = 9001 },
    @{ Name = 'OrderService'; Directory = 'orderservice'; Port = 9002 },
    @{ Name = 'ReportingService'; Directory = 'reportingservice'; Port = 9003 }
)

foreach ($service in $services) {
    $servicePath = Join-Path $projectRoot $service.Directory
    Start-Process -FilePath $env:ComSpec -ArgumentList '/k', 'sbt run' -WorkingDirectory $servicePath
    Write-Output ("Starting {0} on port {1}..." -f $service.Name, $service.Port)
    Start-Sleep -Seconds 5
}

Write-Output 'All services are starting. Wait for each window to report that the server started.'
