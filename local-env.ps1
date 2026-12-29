# Dot-source this script in PowerShell. Secrets remain in this user's Windows profile.
$jdk = "$HOME\.jdks\jdk-21.0.13.1+2"
if (Test-Path "$jdk\bin\javac.exe") {
    $env:JAVA_HOME = $jdk
}
$env:DB_HOST = '127.0.0.1'
$env:DB_PORT = '3306'
$env:DB_USERNAME = 'hostel_app'
$env:DB_TEST_USERNAME = 'hostel_test'
$env:DB_PASSWORD = (Import-Clixml "$env:LOCALAPPDATA\HostelFood\hostel_app.xml" -ErrorAction Stop).GetNetworkCredential().Password
$env:DB_TEST_PASSWORD = (Import-Clixml "$env:LOCALAPPDATA\HostelFood\hostel_test.xml" -ErrorAction Stop).GetNetworkCredential().Password
