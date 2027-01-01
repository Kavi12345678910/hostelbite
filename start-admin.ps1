# Supply -FirstAdmin only when initializing a fresh installation.
param([switch]$FirstAdmin)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
. .\local-env.ps1
$jar = 'target\digital-hostel-food-management-1.0.0.jar'
if (!(Test-Path $jar)) { throw 'Run Maven verify first.' }
try {
    # The running service needs only the live database account.
    Remove-Item Env:DB_TEST_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:HOSTEL_ADMIN_EMAIL,Env:HOSTEL_ADMIN_PASSWORD -ErrorAction SilentlyContinue
    if ($FirstAdmin) {
        $env:HOSTEL_ADMIN_EMAIL = Read-Host 'First administrator email'
        $secret = Read-Host 'New password (12 or more characters, max 72 UTF-8 bytes)' -AsSecureString
        $env:HOSTEL_ADMIN_PASSWORD = [pscredential]::new('admin', $secret).GetNetworkCredential().Password
    }
    & "$env:JAVA_HOME\bin\java.exe" -jar $jar --server.address=127.0.0.1 --server.port=8081
} finally {
    if ($FirstAdmin) {
        Remove-Item Env:HOSTEL_ADMIN_EMAIL,Env:HOSTEL_ADMIN_PASSWORD -ErrorAction SilentlyContinue
        if ($secret) { $secret.Dispose() }
    }
}
