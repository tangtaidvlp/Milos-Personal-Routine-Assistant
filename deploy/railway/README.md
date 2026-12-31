# Deploying on Railway

The AWS files (`docker-compose.prod.yml`, `Caddyfile`, `config.alloy`) are unchanged.

| Service | Root directory | Public domain |
|---|---|---|
| Postgres | Railway template | no |
| app | `/` | no |
| caddy | `/deploy/railway/caddy` | yes |
| alloy | `/deploy/railway/alloy` | no |

## Variables

app:

    PORT=8080
    SPRING_PROFILES_ACTIVE=prod
    SPRING_DATASOURCE_URL=jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}
    SPRING_DATASOURCE_USERNAME=${{Postgres.PGUSER}}
    SPRING_DATASOURCE_PASSWORD=${{Postgres.PGPASSWORD}}
    JAVA_TOOL_OPTIONS=-Xmx768m -Xms256m -XX:+UseSerialGC
    APP_CORS_ALLOWED_ORIGINS=https://app.milosbytomm.site
    JWT_SECRET   (at least 32 bytes, `openssl rand -base64 48`; the app won't start without it)
    GEMINI_API_KEY, SBA_USER, SBA_PASSWORD   (SBA_* must not be blank in prod)
    MAIL_HOST, MAIL_PORT (default 587), MAIL_USERNAME, MAIL_PASSWORD, MAIL_FROM   (SMTP with STARTTLS; only the port may be blank)

caddy:

    PORT=8080
    APP_UPSTREAM=${{app.RAILWAY_PRIVATE_DOMAIN}}:8080

alloy:

    APP_UPSTREAM=${{app.RAILWAY_PRIVATE_DOMAIN}}:8080
    ALLOY_ENV=prod
    GOMEMLIMIT=100MiB
    GRAFANA_PROM_URL, GRAFANA_PROM_USER, GRAFANA_CLOUD_TOKEN

## Moving the data

1. On the old server:
   `docker compose -f docker-compose.prod.yml stop app`, then
   `docker compose -f docker-compose.prod.yml exec -T database pg_dump -U postgres -Fc postgres > milos.dump`
2. Stop the Railway app service.
3. `pg_restore --no-owner --clean --if-exists -d "<Postgres DATABASE_PUBLIC_URL>" milos.dump`
4. Start the app service and check it.
5. Add `api.milosbytomm.site` to the caddy service and create the DNS records Railway shows.

The refresh cookie is `SameSite=Strict`, so sign-in from `app.milosbytomm.site`
only works fully once the API is on `api.milosbytomm.site`.
