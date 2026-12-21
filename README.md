# Notary Public Web Application

A Spring Boot web application for a notary public office: a multilingual public-facing
site (Romanian/English/Hungarian) and a protected admin panel for managing appointments
and documents.

## Tech Stack

- Java 25, Spring Boot 4.1, Maven
- Thymeleaf, Bootstrap 5
- Spring Data JPA, Flyway migrations
- H2 (local dev) / PostgreSQL (docker/prod)
- Spring Security (admin panel)

## Running Locally

```
mvn spring-boot:run
```

This starts the app on the `h2` profile (default), backed by a local file-based H2
database at `data/np-webapp`. The app is available at `http://localhost:8080`.

## Accessing the H2 Console

With the app running locally (`h2` profile), the H2 web console is available at:

```
http://localhost:8080/h2-console
```

Connect using:

| Field       | Value                                          |
|-------------|-------------------------------------------------|
| JDBC URL    | `jdbc:h2:file:./data/np-webapp;AUTO_SERVER=TRUE` |
| User Name   | `sa`                                             |
| Password    | *(leave blank)*                                  |

`AUTO_SERVER=TRUE` lets you connect with the console (or any other client, e.g. a
JetBrains/VS Code database tool) even while the app itself is running — no need to stop
the app first.

The H2 console is only enabled on the `h2` profile; it is not available when running
against PostgreSQL (`docker` profile).

## Outbound Network Access

The admin Statistics > Traffic page resolves each visitor IP's approximate (city-level)
location via a background call to `http://ip-api.com` (`GeoLocationService`). In a
production environment, the firewall/network policy must allow outgoing traffic from the app
to `ip-api.com` on port 80 (plain HTTP - the free tier doesn't offer HTTPS), or these lookups
will simply time out and locations will stay unresolved (shown as `—` in the table) - nothing
else is affected.

The admin Utilitare > Curs valutar tab loads the National Bank of Romania's daily reference
rates from `https://curs.bnr.ro/nbrfxrates.xml` (`ExchangeRateService`, cached for an hour), so
outgoing traffic to `curs.bnr.ro` on port 443 must be allowed too; otherwise that tab shows a
"could not be loaded" message and nothing else is affected. `curs.bnr.ro`'s certificate chains to
the Romanian "certSIGN ROOT CA G2", which the JDK's own CA list lacks, so the app bundles that root
(`src/main/resources/certs/certsign-root-ca-g2.pem`, valid until 2042) and trusts it for this one
client on top of Java's defaults - no truststore setup is needed on any machine.

## Two-Factor Authentication (TOTP)

Admin users can turn on two-factor authentication from **Profil** (any authenticator app:
Microsoft Authenticator, Google Authenticator, Authy...). Each user's TOTP secret is stored
AES-encrypted with the key from `app.security.totp-encryption-key`:

- `h2` profile: a fixed dev-only key in `application.yml`.
- `docker` profile: required `TOTP_ENCRYPTION_KEY` env var (Base64, 32 bytes - generate one
  with `openssl rand -base64 32`). The app won't start without it. Changing it later makes
  every enrolled secret unreadable, so those users would have to be reset.

Lost phone: a TECHNICIAN can turn 2FA off for an ADMIN or UTILIZATOR account from that user's detail page.
For a TECHNICIAN account, reset it directly in the database:

```sql
UPDATE admin_users SET totp_enabled = FALSE, totp_secret = NULL, totp_last_step = NULL
WHERE username = '<username>';
```
