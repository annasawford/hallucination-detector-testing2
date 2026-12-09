# Hallucination Detection System

A Java Spring Boot web app that splits answers into claims and checks them against reference evidence. PostgreSQL stores accounts, question history, and verification results. The app includes Gemini generation, manual answer checking, and an offline demonstration mode.

## Requirements

- JDK 17 or newer (tested locally with JDK 21).
- PostgreSQL with the server running; the setup below uses PostgreSQL 18.
- pgAdmin 4 or the PostgreSQL `psql` command-line tool.
- Internet access on the first build to download dependencies. Generate Mode also needs a Gemini API key and internet; Manual Mode needs internet for Wikipedia. Offline Test Mode and FEVER evaluation need neither after setup.

Maven does not need to be installed separately. The Maven Wrapper downloads it, and `backend/pom.xml` declares Spring Boot 4.1.1, Web MVC, Thymeleaf, Spring Data JPA/Hibernate, Spring Security, the PostgreSQL JDBC driver, and JUnit/Mockito test dependencies.

## 1. Extract and open the project

Extract the ZIP and open the project folder in VS Code. Keep these folders together:

```text
Code_Version_4/              (or your extracted project folder)
  backend/
  frontend/
  database/
    schema.sql
    FEVER/
```

Use a terminal in this folder for the database commands below. Start the application from `backend/` so it can find the HTML, CSS, JavaScript, images, and evaluation files.

## 2. Create the database and demo accounts

The application can create/update tables, but it does **not** create the PostgreSQL database or seed demo accounts automatically. Complete this step before starting it.

**Using pgAdmin 4:**

1. Connect to your local PostgreSQL server using the password chosen during installation.
2. Right-click **Databases → Create → Database**, enter `hallucination_db`, and save.
3. Select `hallucination_db` and open **Query Tool**.
4. Open `database/schema.sql` from the extracted project and execute the entire file. It creates three tables, indexes, and the demo accounts below.

**Alternatively, using PowerShell** from the project folder:

```powershell
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -d postgres -c "CREATE DATABASE hallucination_db;"
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -d hallucination_db -v ON_ERROR_STOP=1 -f ".\database\schema.sql"
```

Enter your PostgreSQL password when prompted. Adjust `18` if your PostgreSQL installation uses another version.

If `hallucination_db` already exists, skip creating it and run the schema against that database. The script preserves existing records and skips demo usernames that already exist; it does not reset their passwords. Run it as `postgres` or an account allowed to create tables and the `pgcrypto` extension used to hash demo passwords.

### Demo logins

| Role | Username | Password |
|---|---|---|
| User | `demo_user` | `DemoUser123!` |
| Admin | `admin_demo` | `AdminDemo123!` |
| Database Admin | `dbadmin_demo` | `DbAdminDemo123!` |

Public registration creates regular User accounts only. The demo credentials are for the local class demonstration.

## 3. Start the application

For a first run without an API key, start in Offline Test Mode.

**Windows PowerShell**, from the project folder:

```powershell
$env:DB_PASSWORD = "your-postgres-password"
$env:APP_TEST_MODE = "true"
cd backend
.\mvnw.cmd spring-boot:run
```

Wait for the application to finish starting, then open [http://localhost:8080](http://localhost:8080). Keep the terminal open; press **Ctrl+C** to stop the app. PostgreSQL data remains saved when the app stops or restarts.

Environment variables apply to the terminal where they are set. If you open a new terminal, set them again. If Java is not found, install a JDK and set `JAVA_HOME` to its installation folder, then reopen the terminal.

### Connection settings

| Variable | Default / purpose |
|---|---|
| `DB_PASSWORD` | Required: your local PostgreSQL password, not an app login password. |
| `DB_USERNAME` | `postgres` |
| `DB_URL` | `jdbc:postgresql://localhost:5432/hallucination_db` |
| `APP_TEST_MODE` | `false`; set `true` to start with the offline demo. |
| `GEMINI_API_KEY` | Optional; needed for Generate Mode. |

If your database name, host, port, or PostgreSQL user differs, set the matching values **before starting the app**. For example, in PowerShell:

```powershell
$env:DB_USERNAME = "your-postgres-user"
$env:DB_URL = "jdbc:postgresql://localhost:5432/your_database"
```

## 4. Try the application

| Mode | How it works | What it needs |
|---|---|---|
| Offline Test Mode | Uses predefined answers and local evidence; Java calculates the verdicts. | PostgreSQL; no external API calls. |
| Manual Mode | You paste an answer; Java checks its claims against live Wikipedia excerpts. | PostgreSQL and internet; no Gemini key. |
| Generate Mode | Gemini generates an answer and judges claims against Wikipedia evidence. If verification fails, the app attempts the Java checker. | PostgreSQL, internet, and a working Gemini key. |

**Offline demo:** Sign in as `demo_user` and submit either `What is Java?` or `What is an IPv4 address?`. The prepared answers include true, false, and unsupported statements so the Java checker can demonstrate different verdicts. Other questions are not supported in Offline Test Mode.

**Switch modes:** Sign in as `admin_demo`, open **API & Models**, and choose **Return to Live Mode** to make Generate and Manual Mode available. The admin can enable Offline Test Mode again on that page. This toggle lasts until changed or the app restarts; restart uses `APP_TEST_MODE`.

**Manual demo:** In live mode, sign in as a User, choose **Manual Mode**, enter `How many bits are in an IPv4 address?`, and paste `An IPv4 address contains 32 bits. An IPv4 address contains 64 bits.` Submit and expand the claim evidence. Live retrieval can affect the verdicts.

**Generate Mode:** Before starting the app, set `$env:GEMINI_API_KEY = "your-gemini-api-key"` in PowerShell. Alternatively, an Admin can enter a temporary key under **API & Models**; it is kept in memory and cleared on restart. When generation fails, the app switches the form to Manual Mode and keeps the question.

Users can view and delete their own history. Admins can view statistics and run FEVER evaluation. Database Admins can browse, edit, and delete accounts, saved questions, and claim results.

**Wikipedia settings:** As an Admin, open **Manage Datasets** to set articles per search (1–5, default 5) and requested excerpt length (100–1200 characters, default 1200). Save applies the values to future live Wikipedia searches for all users; **Reset to Defaults** restores the original values. These settings are kept in memory and reset on application restart. Offline Test Mode and FEVER evaluation use saved evidence and are unaffected. Shorter excerpts may reduce the evidence available to the checker.

## Results and limitations

- **Hallucination score:** contradicted claims divided by resolved claims, multiplied by 100.
- **Accuracy score:** supported claims divided by resolved claims, multiplied by 100. This is agreement with retrieved evidence, not a guarantee of factual accuracy.
- **Verification coverage:** resolved claims divided by all extracted claims, multiplied by 100.

Resolved claims are Supported or Contradicted. Unresolved claims are excluded from the first two scores; those scores show N/A when nothing is resolved. Finding a related article alone does not establish support.

The Java checker uses word overlap, negation checks, and limited numerical comparison. It can miss paraphrases and contradictions; Insufficient Evidence means it could not establish a verdict. It is not a general semantic fact-checking model.

## Database structure and operations

The complete PostgreSQL definitions are in [database/schema.sql](database/schema.sql).

| Table | Stored information | Relationship |
|---|---|---|
| `app_user` | ID, unique username, BCrypt password hash, and role. | One user owns many questions. |
| `saved_query` | Question, answer, timestamp, owner, verdict counts, and verification percentages. | `owner_id` references `app_user.id`. |
| `claim_result` | Claim text, verdict, evidence source, explanation, and timestamp. | `saved_query_id` references `saved_query.id`. |

Create happens through registration and question verification; Read through history, results, and database pages; Update and Delete through Database Admin forms, with users also able to delete their own history. Editing a question or answer clears its stale claim results and scores. Editing or deleting a claim recalculates its parent question's scores. Question deletion removes its child claims first.

Passwords use BCrypt, Spring Security restricts routes by role, and Spring Data JPA binds query parameters. Registration validates usernames and password limits; history operations check ownership. Database failures are logged and shown as readable errors. Database credentials come from the environment rather than being stored in the source code.

### Backup and restore

In pgAdmin, right-click `hallucination_db`, select **Backup**, choose a filename and **Custom** format, then run the backup. To restore, create an empty database, right-click it, select **Restore**, and choose that backup file. Set `DB_URL` to the restored database before starting the application if its name differs.

## FEVER evaluation

Sign in as `admin_demo`, open **Manage Datasets**, and click **Run Evaluation**. The same Java fact checker evaluates 14 reviewed claims against saved Wikipedia reference summaries; six additional cases are excluded pending review. Unresolved predictions count as incorrect for scored cases. This evaluation needs no Gemini key or internet after setup, but PostgreSQL is still needed for login.

Keep the complete `database/FEVER/` folder with the project, including `fever_sample_20.jsonl`, `fever_sample_20_evidence.jsonl`, and `fever_sample_20_evidence.manifest.json`. The latest report lasts for the login session and is not stored in PostgreSQL. This small general-knowledge diagnostic is not an official FEVER score or a measure of CS-domain accuracy. See the [evidence documentation](database/FEVER/fever_sample_20_evidence.README.md).

## Tests and build

From `backend/`, in PowerShell:

```powershell
.\mvnw.cmd test
.\mvnw.cmd clean verify
```

The first command runs the JUnit tests. The second runs the tests and creates the executable JAR in `backend/target/`. Tests cover validation, verification, FEVER loading/evaluation, permissions, database error handling, and record/score updates. Service/controller unit tests use mocks; passing them does not replace checking your actual PostgreSQL connection and GUI.

To run just the database record service tests:

```powershell
.\mvnw.cmd "-Dtest=DatabaseRecordServiceTest" test
```

To run the packaged app, use the following from `backend/` with the same environment variables and sibling folders:

```text
java -jar target/hallucinationdetector-0.0.1-SNAPSHOT.jar
```

## Troubleshooting

- **Database does not exist / connection refused:** Create `hallucination_db`, start PostgreSQL, and check `DB_URL` and the server port.
- **Password authentication failed:** Check `DB_PASSWORD` and `DB_USERNAME` in the terminal starting the backend.
- **Demo login fails:** Run all of `database/schema.sql` against the same database configured in `DB_URL`. Existing demo usernames keep their previous passwords.
- **Gemini unavailable:** Check the key and provider quota, or use Manual Mode with internet. Use Offline Test Mode to demonstrate without any external API.
- **FEVER files missing or invalid:** Restore the complete, unedited `database/FEVER/` folder and run the app from `backend/`.
- **Pages or styles missing:** Keep `frontend/` beside `backend/`, and start the app from `backend/`; do not open the HTML files directly.
- **Port 8080 already in use:** Stop the other app instance before starting another one.
