# Flatina Fresh

A home-cooked HelloFresh: keep your recipe cards in one place, plan meals on a weekly calendar, and get a
combined shopping list for the week.

- **Recipes**: scan both sides of a HelloFresh card (Claude reads it into title, times, 2- and 4-person
  ingredient amounts, pantry items and steps, then you review it), add one by hand, or import a bundle.
- **Meal plan**: pick recipes for each day of the week, at 2 or 4 servings.
- **Shopping list**: ingredients for the week, added up across recipes (tbsp/tsp/cups are combined),
  grouped by store section, with pantry staples listed separately. Check items off as you shop.
- **My products**: save the brand, package size and store item number (or link) you buy for an ingredient, once.
  The shopping list then shows that product and how many packages cover the week (6 tbsp soy sauce is one
  10 fl oz bottle), and items you mark as "always have" start out ticked. **Copy order list** copies everything
  still unticked, grouped by aisle, to paste beside a store's site.
- **Grocery order**: mark a week's order as placed, with where it's from, the order number, total, expected
  delivery and notes, or skip a week (vacation, a break). Each person can get **email reminders** on the days they
  choose to place next week's order (Account page); a reminder also mentions this week's order if it isn't marked
  placed, and ordered or skipped weeks get none.
- **Automatic picks**: if nothing is picked for next week once this week starts, three meals are picked at random:
  none from this week, each from a different category (beef, pork, poultry, seafood, veggie...). Change or clear
  them freely; a week is only picked for once, and skipped weeks never are.
- **Sign-in**: email and password, or **Sign in with Google**. Google finds your account by its verified email, so
  an account made with a Gmail address and a password works both ways.
- **Invite-only membership**: accounts come from invites. Any member can invite someone by email, either to make an
  account of their own (an *independent* member, with their own plan, list and products) or, from a family, to join
  that family. Someone who already has an account sees a family invite on their Family page and can switch families
  (with a warning about what they leave). Invite links work once, expire after 7 days, are emailed when email is set
  up (and can always be copied), and can be cancelled by the sender, the family admin or an app admin. Each person can
  have 10 open invites and send 20 a day (app admins have no limit). An app admin can turn on **open sign-up**, which
  lets anyone make an account from the sign-in page (off by default).
- **Families**: one at a time. An independent member can start a family (their plan comes with them) and is its
  **family admin**, who renames it, removes members and can hand the role on. If the admin leaves, the member who
  joined earliest takes over. Joining a family puts your own plan away; leaving brings it back as you left it. When
  the last member leaves, the family is deleted and its family recipes go back, private, to whoever added them.
- **Recipe visibility**: recipes are for *everyone* (global), your *family*, or *just you*. New ones start private
  (global for app admins). Share a private recipe with your family, or ask to share it with everyone, which an app
  admin approves; only app admins change or delete global recipes. Anyone in a family can change its recipes. A recipe
  on your family's plan can be opened by the whole family. Ratings and comments are only seen by people who can see
  the recipe.
- **Admin**: add users, reset passwords, take someone out of a family, approve recipes for everyone, turn open
  sign-up on or off, and import recipe bundles (imported recipes are global).

The stack mirrors RPOC: Spring Boot 3.5 (Java 21) + PostgreSQL + Flyway for the API, Vue 3 for the client,
deployed to Cloud Run by GitHub Actions.

```
flatina-fresh-api/      Spring Boot API (port 8080)
flatina-fresh-client/   Vue 3 + Vite client, served by nginx in its container
gcp-deployment/         setup.sh: provisions the Google Cloud project and GitHub deploy access
.github/workflows/      tests.yml (PRs and main), deploy.yml (Cloud Run)
```

## Run it locally

Needs Java 21, Maven, Node 22, and PostgreSQL (or Docker).

```bash
docker compose up -d                         # PostgreSQL on localhost:5432 (db/user/password: flatina)

cd flatina-fresh-api
ADMIN_EMAIL=you@example.com ADMIN_NAME=Tom ADMIN_PASSWORD=change-me mvn spring-boot:run

cd ../flatina-fresh-client
npm install
npm run dev                                  # http://localhost:5173
```

Sign in with the `ADMIN_EMAIL` / `ADMIN_PASSWORD` you started the API with. That account is created on
first start; after that, change its name, email and password in the app.

Everyone signs in with their email; their name is just what the app calls them and needn't be unique. Accounts
made before emails still sign in with their old username, and the app then asks them to add an email. On start,
the API adds `ADMIN_EMAIL` to the pre-email account named `ADMIN_USERNAME` (and renames it to `ADMIN_NAME`, if
set).

To try card scanning locally, also set `ANTHROPIC_API_KEY` when starting the API. To try Google sign-in, set
`GOOGLE_CLIENT_ID` (a client that lists `http://localhost:5173` as an origin) and open the app at `localhost:5173`.

Tests: `mvn verify` in `flatina-fresh-api` (uses an in-memory H2 database), and `npm run lint && npm run build`
in `flatina-fresh-client`.

## API configuration

| Variable | Purpose | Default |
| --- | --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL connection | local `flatina` database |
| `JWT_SECRET` | Signs login tokens | dev-only value |
| `ADMIN_EMAIL`, `ADMIN_NAME`, `ADMIN_PASSWORD` | First admin account, created if there's no admin yet | none |
| `ADMIN_USERNAME` | Pre-email admin account to add `ADMIN_EMAIL` to | `admin` |
| `CORS_ALLOWED_ORIGINS` | Comma-separated client origins | `http://localhost:5173` |
| `ANTHROPIC_API_KEY` | Enables card scanning | none (scanning returns an error) |
| `SCAN_MODEL` | Claude model for scanning | `claude-opus-5-5` |
| `JOB_TOKEN` | Turns on `POST /api/jobs/hourly` (automatic picks, reminders), called with an `X-Job-Token` header | none (off) |
| `APP_TIME_ZONE` | When a week starts for automatic picks; reminder time zone for people who haven't saved theirs | `America/New_York` |
| `APP_URL` | The app's address, for links in reminder emails | `http://localhost:5173` |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP sign-in for reminder emails (for Gmail: the address and an app password) | none (no email) |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_FROM` | SMTP server and From address | `smtp.gmail.com`, `587`, `MAIL_USERNAME` |
| `GOOGLE_CLIENT_ID` | OAuth Web client ID for "Sign in with Google" | none (password sign-in only) |

The API scales to zero on Cloud Run, so it can't keep a timer of its own: the deploy creates a Cloud Scheduler job
that calls `/api/jobs/hourly` every hour. Locally, run the jobs by hand with
`curl -X POST -H "X-Job-Token: $JOB_TOKEN" localhost:8080/api/jobs/hourly`.

The client reads its API URL at runtime from `config.js`, which the container writes from `API_URL`.

## Deploying to Google Cloud

Flatina Fresh gets its own Google Cloud project so its billing, access and data stay separate from RPOC.

1. Run `gcp-deployment/setup.sh` (needs `gcloud` signed in as an owner, and a billing account). It creates the
   project, Artifact Registry, a Cloud SQL PostgreSQL 16 instance (`db-f1-micro`), a runtime service account,
   and a `github-deployer` service account that GitHub Actions can use through Workload Identity Federation
   (only from this repository). If `gh` is signed in, it also sets the GitHub environment variables and
   secrets; otherwise it prints them. Answers are saved to `gcp-deployment/deploy-config.env` (git-ignored).
2. Optional: add an `ANTHROPIC_API_KEY` secret to the `development` environment to turn on card scanning.
   For order reminder emails, `setup.sh` asks for a Gmail address and app password (`MAIL_USERNAME`,
   `MAIL_PASSWORD` secrets); another SMTP provider works too with the `MAIL_HOST`/`MAIL_PORT`/`MAIL_FROM` variables.
3. Optional, for **Sign in with Google** (once the app's URL is known). In the Cloud Console for the project:
   - **Google Auth Platform > Branding**: app name, your email as support and developer contact; audience
     **External**. Then **Audience > Publish app** (it only asks for name and email, so Google doesn't need to
     review it; while it's in testing, only the test users you list can use it).
   - **Clients > Create client**: type **Web application**; **Authorized JavaScript origins**: the app's URL
     (the `flatina-client` Cloud Run URL) and `http://localhost:5173`. No redirect URIs and no client secret
     are needed: the browser gets an ID token from Google and the API checks it.
   - Re-run `setup.sh` and give it the client ID (`GOOGLE_CLIENT_ID` variable), then deploy.
4. Push to `main` (or run **Build and Deploy** by hand). The workflow builds both images, deploys the
   `flatina-api` and `flatina-client` Cloud Run services, and prints the app URL in the run summary.
   Database migrations run when the API starts.

### Custom domain (optional)

To serve the app at your own domain (for example `https://flatinafresh.com`) instead of the `run.app` address:

1. Verify the domain with Google: `gcloud domains verify flatinafresh.com` opens Search Console; add the TXT
   record it shows at your DNS host and press **Verify**.
2. Map it to the client service: `gcloud beta run domain-mappings create --service flatina-client
   --domain flatinafresh.com --region us-central1`, then
   `gcloud beta run domain-mappings describe --domain flatinafresh.com --region us-central1` lists the DNS
   records to add. On Cloudflare, set them to **DNS only** (grey cloud) so Google can issue the certificate.
3. Re-run `setup.sh` and give it the address (`APP_URL` variable), then deploy. The API then allows that origin
   (the Cloud Run URLs keep working) and reminder emails link to it.
4. For Google sign-in, add the address to the OAuth client's **Authorized JavaScript origins**.

Publishing a GitHub release deploys to the `production` environment instead, once one is set up (run
`setup.sh` again with environment `production`).

| GitHub environment setting | Kind |
| --- | --- |
| `PROJECT_ID`, `PROJECT_NUMBER`, `REGION`, `SQL_CONNECTION_NAME`, `DB_NAME`, `DB_USERNAME`, `RUNTIME_SERVICE_ACCOUNT`, `ADMIN_USERNAME`, `ADMIN_NAME` | variables |
| `DB_PASSWORD`, `JWT_SECRET`, `ADMIN_PASSWORD`, `ADMIN_EMAIL`, `JOB_TOKEN` | secrets |
| `ANTHROPIC_API_KEY`, `MAIL_USERNAME`, `MAIL_PASSWORD` | optional secrets |
| `REPO`, `API_SERVICE_NAME`, `FRONTEND_SERVICE_NAME`, `CORS_ALLOWED_ORIGINS`, `APP_TIME_ZONE`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_FROM`, `GOOGLE_CLIENT_ID`, `APP_URL` | optional variables |

## Importing recipes

Admin > Import recipes takes a `recipes.json` file (an array of recipes in the API's recipe format, each with
an optional `images` list of file names) plus the image files. Recipes whose title already exists are
skipped. Card scans and recipe bundles are kept out of this repository because it is public.
