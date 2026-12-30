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

## Running with Docker and Umami

`docker-compose.yml` defines four services: the app (`docker` profile) + its PostgreSQL, and
[Umami](https://umami.is) (usage statistics for the public pages) + its own PostgreSQL. During
development only the Umami part runs in Docker; the app runs from VS Code as usual.

Public pages load Umami's tracker only when a website ID is configured; admin pages never do.
Without an ID the app behaves exactly as before, so none of this is required for day-to-day work.

### One-time setup

1. `cp .env.example .env` (gitignored) and fill in the empty values:
   - `DB_PASSWORD`, `UMAMI_DB_PASSWORD`: any random string, e.g. `openssl rand -hex 16`
   - `TOTP_ENCRYPTION_KEY`: `openssl rand -base64 32` (changing it later invalidates enrolled 2FA)
   - `UMAMI_APP_SECRET`: `openssl rand -hex 32`

   Compose checks every variable in the file, so all of them are needed even to start only Umami.
2. `docker compose up -d umami`, wait until `docker compose ps` shows it `(healthy)`, open
   `http://localhost:3000`, log in with `admin` / `umami` and change that password
   (**Settings > Profile**).
3. **Settings > Websites > Add website** (any name, domain `localhost` for dev or the real domain
   for production) and copy its **Website ID**.

### Development (app in VS Code, Umami in Docker)

1. `docker compose up -d umami` (if not already running).
2. Create `src/main/resources/application-local-dev.yml` (gitignored) with the website ID - or add
   the block to it if you already use it for mail:
   ```yaml
   app:
     analytics:
       umami:
         website-id: "<website ID>"
   ```
3. Start the app with **both** `h2` and `local-dev` profiles: the VS Code launch configuration
   needs `"args": "--spring.profiles.active=h2,local-dev"` (start it from the Run and Debug panel;
   the Run link above `main()` and the Spring Boot Dashboard ignore `launch.json` args), or
   `./mvnw spring-boot:run -Dspring-boot.run.profiles=h2,local-dev`. The startup log must say
   `The following 2 profiles are active: "h2", "local-dev"`.
4. Open `http://localhost:8080/ro`; the page source contains
   `<script defer src="http://localhost:3000/script.js" data-website-id="...">`, and the visit shows
   up in Umami under the website's **Realtime** view within a few seconds.

Locally Umami shows browser/OS but **no location**: every visit reaches it from the Docker gateway
address (a private IP). Ad blockers (uBlock Origin, Brave Shields, ...) block the tracker, sometimes
without listing the request in DevTools - allow `localhost` or use a browser without extensions.

### Deployment (full stack in Docker)

1. Do the one-time setup above on the server, with the real domain in step 3.
2. In `.env` set `UMAMI_WEBSITE_ID` and `UMAMI_SCRIPT_URL`. The script URL is loaded by the
   *visitor's* browser, so it must be Umami's public HTTPS address, e.g.
   `https://stats.example.com/script.js` (a plain-`http` script on an `https` site is blocked). The
   app's CSP allows that origin automatically. Set real SMTP values and `MAIL_ENABLED=true` to send
   booking emails.
3. Set `app.base-url` in `application.yml` to the real domain (canonical URLs, sitemap).
4. `docker compose up -d --build` - app on port 8080, Umami on port 3000.
5. Put an HTTPS reverse proxy in front of both (e.g. `example.com` -> `:8080`,
   `stats.example.com` -> `:3000`) and don't expose 8080/3000 to the internet directly. The proxy
   must pass the visitor's IP in `X-Forwarded-For`, or Umami can't resolve locations.
6. Log in to the app and change the seeded `admin` / `admin` account.

Uploaded documents and logs live in the `app-data` volume, the databases in `postgres-data` /
`umami-db-data`, so all of them survive rebuilds. The app container runs on `Europe/Bucharest` time.

### Useful commands

- Logs: `docker compose logs -f app` (or `umami`)
- Rebuild the app after code changes: `docker compose up -d --build app`
- Stop everything, keep the data: `docker compose down`
- Stop everything and **delete all data** (databases, documents, statistics): `docker compose down -v`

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
