# Publish Trim

GitHub Pages hosts the static showcase. It works on its own. To let visitors create links and follow redirects, run the Spring Boot application on Render with PostgreSQL. Each site has its own homepage, canonical URL and sitemap.

## 1. Publish the showcase on GitHub Pages

1. Create an empty public GitHub repository, for example `trim`. Put the contents of the project folder at the root. The root should contain `pom.xml`, `render.yaml`, `.github/` and `docs/`. Keep hidden files such as `.github/workflows/pages.yml` and `.mvn/`. Keep `.env` private. Use Git or GitHub Desktop so hidden files make it into the repository.
2. Open **Settings → Pages**. Under **Build and deployment**, select **GitHub Actions** as the source.
3. In **Actions → Publish Trim showcase**, choose **Run workflow** on the default branch. Open the deployment link in the successful run. For a project repository, the usual URL is `https://OWNER.github.io/trim/`.
4. For automatic updates, open **Settings → Secrets and variables → Actions → Variables** and create the repository variable `TRIM_PAGES_ENABLED` with value `true`. Future pushes to the default branch republish the showcase. Changes to variables alone require another manual run.

If you downloaded a ZIP and want to push from the command line, extract it and open a terminal inside the folder containing `pom.xml`. For a fresh checkout with no Git history, replace OWNER and the repository name below before running these commands. Check the staged file list before committing.

```sh
git init -b main
git add .
git update-index --chmod=+x mvnw
git status --short
git commit -m "Add Trim application and showcase"
git remote add origin https://github.com/OWNER/trim.git
git push -u origin main
```

The workflow generates `_site/` from a list of public assets. It uses the actual GitHub repository and Pages URL to create the GitHub link, canonical URL, social preview, structured data and sitemap. Screenshots remain interactive without a backend. For a custom domain, follow [GitHub’s domain guide](https://docs.github.com/en/pages/configuring-a-custom-domain-for-your-github-pages-site), enable HTTPS and rerun the workflow after DNS resolves. Use separate hostnames for the showcase and the app.

## 2. Connect PostgreSQL and deploy the application

1. Create a [Neon](https://neon.com/) PostgreSQL database in a region near the Render service. In **Connect**, select a direct connection with pooling off. Save the hostname, database name, role and password privately. The role needs permission to create tables for Flyway migrations.
2. In the [Render dashboard](https://dashboard.render.com/), select **New → Blueprint**, connect the repository and choose the default branch. Render reads [render.yaml](../render.yaml). Review the plan and region before creating resources. The blueprint requests one free Docker web service. If the service name is taken, change the name in the blueprint.
3. Set the three prompted values below in Render. Keep credentials out of GitHub Pages variables and the JDBC URL.
4. Apply the blueprint. Render builds the Java 21 application from source, supplies `PORT` and `RENDER_EXTERNAL_URL`, and checks `/actuator/health/readiness`. Subsequent automatic deploys wait for the connected repository checks to pass.
5. Visit the assigned HTTPS URL and check that the readiness endpoint returns `{"status":"UP"}`. Create a short link for `https://example.org/`, open it in a private window and check the destination. Test a downloaded QR code too.

| Render variable | Value |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://HOST:5432/DATABASE?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory` |
| `SPRING_DATASOURCE_USERNAME` | Neon database role |
| `DB_PASSWORD` | Password for that role |

Replace HOST and DATABASE. Use the literal ampersand in Render. The Java SSL factory uses the JRE trust store to validate the certificate. The production profile requires an HTTPS public origin, uses secure cookies and disables Swagger. For a custom app domain, configure it in Render first. Once HTTPS works, set `TRIM_PUBLIC_BASE_URL` in Render to the final origin, such as `https://go.example.org`. Use no path, query or fragment. Keep the previous hostname serving redirects if links have already been shared.

**Hosting limits.** The Render service uses a single Java process, a small connection pool and synchronous click aggregation. Sessions and rate limits reset on restart. Free services can sleep, delaying the first redirect. Use an always-on plan for dependable links. The three-replica benchmarks describe the separate [distributed setup](../README.md#distributed-mode). Before opening public registration, review [abuse controls and operational limits](security.md) and set up monitoring and backups.

## 3. Connect the two sites

In GitHub, set the Actions repository variable `TRIM_PUBLIC_BASE_URL` to the verified app origin. Rerun **Publish Trim showcase**. Check that **Open Trim** opens the application. This GitHub variable controls only the public link on the showcase. Omit it to keep the standalone tour. No database credentials belong in the showcase.

## 4. Request indexing

1. In [Google Search Console](https://search.google.com/search-console/about), add a URL-prefix property for the exact Pages URL including the project path and trailing slash. Add the application URL separately when live. A domain property uses DNS verification instead.
2. For HTML tag verification, copy only the `content` token for each property. Set `TRIM_PAGES_VERIFICATION` in GitHub Actions repository variables for the showcase. Set `TRIM_GOOGLE_SITE_VERIFICATION` in Render’s environment for the app. Republish or redeploy the respective site, then choose **Verify**. Leave the tokens in place.
3. Submit each site's `sitemap.xml`, for example `https://OWNER.github.io/trim/sitemap.xml` and `https://YOUR-APP.onrender.com/sitemap.xml`. The app sitemap lists the public homepage. Login, account pages and short codes stay out of it.
4. Use **URL inspection → Test live URL → Request indexing** for each homepage. Link to the showcase from the repository’s About field and your portfolio. Track queries, impressions and clicks over time.

Google decides when to crawl, index and rank a site. A passing technical audit cannot guarantee a search position. The showcase targets searches about the Java project and the application targets people who want to shorten a URL.

## Local verification

With Node 22 or newer, the Pages build uses only built-in modules. This example uses a temporary local build setting in a POSIX shell. Replace the repository slug with your own.

```sh
GITHUB_REPOSITORY=OWNER/trim npm run build:pages
python3 -m http.server 8080 --bind 127.0.0.1 --directory _site
```

Open `http://127.0.0.1:8080/`. To run the browser checks, use `npm ci`, `npx playwright install chromium` and `npm run test:pages`. The checks exercise both a repository subpath and a custom domain. The workflow in [verify.yml](../.github/workflows/verify.yml) also starts an isolated production-profile container against a local PostgreSQL fixture and runs `node scripts/check-prod.mjs`. The test creates a disposable link.
