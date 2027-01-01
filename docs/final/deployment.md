# HostelBite 1.0.0 · Installation and deployment

## Existing Windows installation

From the directory containing `pom.xml`, check `Get-Service MYSQL80`. Start that
service if necessary in elevated PowerShell. Check `Get-NetTCPConnection -LocalPort
8081 -State Listen` before launching a second instance. Use the existing accounts.

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\start-admin.ps1
```

Open http://127.0.0.1:8081/login. An expired form needs a fresh sign-in after
a restart. Stop the foreground process with Ctrl+C. Windows credential XML
files are specific to one user and machine. The packaged JAR can instead use
environment variables directly, as below.

## New installation or evaluation machine

1. Install JDK 21, set JAVA_HOME, and install MySQL 8 with TLS. Confirm
   `java -version`, `mysql --version` and the correct database host and port.
2. Inspect `database/schema.sql` and `database/seed.sql`. Only on an unused
   installation execute schema then seed as the schema owner. They create
   `hostel_food_management` and the three meal types. Never reset a populated
   database. A prebuilt JAR needs only the live schema.
3. Create a dedicated database account `hostel_app` for the app host, with
   a unique password and REQUIRE SSL. Grant SELECT, INSERT, UPDATE and DELETE
   on that schema only. Verify `SHOW GRANTS` and isolation; escape underscores
   in database-level GRANT patterns. Use an independent `hostel_test` account
   and a separate `hostel_food_management_test` schema if building from source.
   For that empty test schema run copies of both SQL files with the database
   name replaced throughout. Do not point the test user at live data.
4. Use the environment variable names in `.env.example`. The file itself is
   not automatically loaded. Never put passwords on a command line. Example
   for PowerShell on a new machine, with the JAR in the current directory:

```powershell
$env:DB_HOST='127.0.0.1'
$env:DB_PORT='3306'
$env:DB_USERNAME='hostel_app'
$env:DB_PASSWORD=(Get-Credential -UserName hostel_app -Message 'MySQL application login').GetNetworkCredential().Password
$env:HOSTEL_ADMIN_EMAIL=Read-Host 'First admin email'
$env:HOSTEL_ADMIN_PASSWORD=(Get-Credential -UserName $env:HOSTEL_ADMIN_EMAIL -Message 'Set first admin password').GetNetworkCredential().Password
java -jar .\digital-hostel-food-management-1.0.0.jar --server.address=127.0.0.1 --server.port=8081
```

5. Use a password of 12 or more characters, at most 72 UTF-8 bytes. After
   confirming first sign-in, stop with Ctrl+C, run
   `Remove-Item Env:HOSTEL_ADMIN_EMAIL,Env:HOSTEL_ADMIN_PASSWORD` and run only
   the `java -jar` line again. Bootstrap never resets an existing administrator.
6. For a source build, also provide `DB_TEST_USERNAME` and `DB_TEST_PASSWORD`,
   then run `.\mvnw.cmd -ntp verify` (`./mvnw -ntp verify` on Linux).
   The JAR is written to `target`. The Chrome workflow is opt-in; follow the
   README on the configured computer, or set NODE_PATH and HOSTEL_BROWSER_TEST
   and run the wrapper directly with environment variables on another machine.

## Service deployment

Use one process under a dedicated OS account. Keep the Java port private.
For phones, serve the same origin through a reverse proxy with trusted HTTPS,
overwriting forwarded headers at the proxy. For example, with an existing
TLS-enabled nginx server running on the same host:

```nginx
location / {
    proxy_pass http://127.0.0.1:8081;
    proxy_set_header Host $host;
    proxy_set_header Forwarded "";
    proxy_set_header X-Forwarded-Proto https;
    proxy_set_header X-Forwarded-Host $host;
    proxy_set_header X-Forwarded-Port 443;
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_set_header X-Forwarded-Prefix "";
}
```

For this proxy configuration only, set `SERVER_FORWARD_HEADERS_STRATEGY=framework`
and `SERVER_SERVLET_SESSION_COOKIE_SECURE=true`. Use a trusted MySQL CA and
`DB_SSL_MODE=VERIFY_IDENTITY` for remote DB connections. Provide a stable random
`HOSTEL_REMEMBER_KEY` of at least 32 characters through a secret store. Set
`FCM_ENABLED=false` unless following [Firebase setup](../phase-7-checks.md).
Synchronize clocks; business rules use Asia/Kolkata. Keep the service running
for the scheduler. Do not scale to multiple JVMs without shared pass/session storage.

## Release, backup and recovery

* Before changing versions, retain the previous JAR/config and use a dedicated
  backup account. Example: `mysqldump --login-path=backup --single-transaction
  --no-tablespaces --result-file=hostel-backup.sql hostel_food_management`.
  Write outside the web root and repository, protect and encrypt the backup,
  and rehearse recovery in a separate empty instance before relying on it.
* Verify the release digest with `Get-FileHash <jar> -Algorithm SHA256`.
  Deploy outside meal service. After launch check login returns 200, private
  pages redirect anonymous users, and the admin dashboard opens. Check logs
  for scheduler errors and test a camera with permission on a real HTTPS phone.
* This release has no schema changes. If startup fails, stop only this instance
  and launch the previous JAR with its matching config. Do not restore over
  new attendance. Reconcile any data recovery separately with the operator.
* The local Windows deployment is the demonstrated environment. The proxy,
  phone camera, live FCM and disaster recovery require site-specific validation.
