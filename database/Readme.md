# Hallucination Detector - Database Documentation

## Requirements

- Install PostgreSQL and ensure its server is running.
- Use pgAdmin 4 or PostgreSQL's `psql` command-line tool.
- Have the password chosen for the PostgreSQL `postgres` account during installation.

The PostgreSQL JDBC driver, Spring Data JPA, and Hibernate are managed through `backend/pom.xml` and downloaded by the Maven Wrapper.

## 1. Create the database

In pgAdmin 4:

1. Connect to your local PostgreSQL server.
2. Right-click **Databases → Create → Database**.
3. Enter `hallucination_db` and save.

Skip this step if the database already exists.

## 2. Run the schema

1. Select `hallucination_db` and open **Query Tool**.
2. Open `schema.sql` from this `database` folder.
3. Execute the entire file. It creates the `app_user`, `saved_query`, and `claim_result` tables, their relationships and indexes, and the demo accounts below.

Run the script as `postgres` or an account allowed to create tables and the `pgcrypto` extension. The application can create/update tables, but it does not create the database or automatically load demo accounts.

Alternatively, run these PowerShell commands from the project root (the folder containing `backend`, `frontend`, and `database`):

```powershell
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -d postgres -c "CREATE DATABASE hallucination_db;"
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -d hallucination_db -v ON_ERROR_STOP=1 -f ".\database\schema.sql"
```

Adjust `18` to your PostgreSQL version and enter your PostgreSQL password when prompted. Skip the first command if the database already exists.

The schema preserves existing records and skips demo usernames that already exist. Running it again does not reset existing passwords.

## 3. Configure the application connection

In the PowerShell terminal where you will start the backend:

```powershell
$env:DB_PASSWORD = "your-postgres-password"
```

The default connection settings are:

| Setting | Default |
|---|---|
| Host | `localhost` |
| Port | `5432` |
| Database | `hallucination_db` |
| PostgreSQL user | `postgres` |

If your setup differs, set the matching values before starting the application:

```powershell
$env:DB_USERNAME = "your-postgres-user"
$env:DB_URL = "jdbc:postgresql://localhost:5432/your_database"
```

Environment variables must be set again when using a new terminal.

## Demo application accounts

These are application logins created by `schema.sql`, separate from your PostgreSQL credentials:

| Role | Username | Password |
|---|---|---|
| User | `demo_user` | `DemoUser123!` |
| Admin | `admin_demo` | `AdminDemo123!` |
| Database Admin | `dbadmin_demo` | `DbAdminDemo123!` |

These accounts are for the local demonstration. Public registration creates only regular User accounts; it cannot create Admin or Database Admin accounts.

## Database Tables

### 1. app_user

Stores registered accounts and account permissions.

| Column | Data Type | Description |
|---|---|---|
| id | BIGINT | Generated primary key |
| username | VARCHAR(255) | Required, unique username; registration accepts 3-50 characters |
| password_hash | VARCHAR(255) | Required BCrypt password hash |
| role | VARCHAR(255) | Required role: USER, ADMIN, or DB_ADMIN |

### 2. saved_query

Stores submitted questions, answers, verification scores, and question ownership.

| Column | Data Type | Description |
|---|---|---|
| id | BIGINT | Generated primary key |
| question | TEXT | Required user-submitted question |
| answer | TEXT | Generated or manually submitted answer |
| created_at | TIMESTAMP(6) WITHOUT TIME ZONE | Creation timestamp |
| owner_id | BIGINT | Foreign key referencing app_user.id |
| hallucination_score | DOUBLE PRECISION | Contradicted / resolved claims × 100 |
| accuracy_score | DOUBLE PRECISION | Supported / resolved claims × 100 |
| verification_coverage | DOUBLE PRECISION | Resolved / total claims × 100 |
| supported_claims | INTEGER | Number of supported claims |
| contradicted_claims | INTEGER | Number of contradicted claims |
| unresolved_claims | INTEGER | Number of unresolved claims |

Resolved means Supported or Contradicted. Unresolved claims are excluded from hallucination and accuracy percentages. Those scores are null when no claim has a definite verdict. Older records can also have null summary fields. The accuracy score measures agreement with evidence rather than guaranteed factual accuracy.

### 3. claim_result

Stores individual claims extracted from answers and their verification results.

| Column | Data Type | Description |
|---|---|---|
| id | BIGINT | Generated primary key |
| saved_query_id | BIGINT | Required foreign key referencing saved_query.id |
| claim_text | TEXT | Required extracted claim |
| verdict | VARCHAR(255) | Required verification verdict |
| evidence_source | TEXT | Source URL, when available |
| explanation | TEXT | Explanation of the verdict and matching evidence |
| created_at | TIMESTAMP(6) WITHOUT TIME ZONE | Creation timestamp |

## Database Relationships and Indexes

- One user can own multiple saved questions: `saved_query.owner_id` references `app_user.id`.
- One saved question can contain multiple claim results: `claim_result.saved_query_id` references `saved_query.id`.
- The application removes child claims before deleting a question; these foreign keys do not use automatic cascading deletion.
- The schema includes indexes for question ownership/history order, a question's claim results, verdict totals, and account roles. Usernames have a unique constraint.

## CRUD Operations

Create, Read, Update, and Delete are available across the three core tables:

| Table | Create | Read | Update | Delete |
|---|---|---|---|---|
| app_user | Registration or demo seed script | Database Admin account view | Database Admin account edit | Database Admin account deletion, subject to account protection and foreign-key constraints |
| saved_query | Submit a question and answer for verification | User history and Database Admin view | Database Admin question/answer edit | User deletes their own history, or Database Admin deletes the question |
| claim_result | Save a question's verification results | Claim details in history and Database Admin view | Database Admin claim edit | Database Admin claim deletion, or deletion with its parent question |

`DatabaseRecordService.java` keeps related records consistent:

- Changing a saved question or answer removes stale claims and clears its old scores. Unchanged content preserves its results.
- Editing a claim adds a manual-edit note and recalculates the parent question's scores.
- Deleting a claim recalculates the parent's scores from the remaining claims.
- Related service changes run in transactions. Data persists in PostgreSQL across application restarts.

## Database Backup

1. Open pgAdmin 4.
2. Right-click `hallucination_db` and select **Backup**.
3. Choose a destination filename.
4. Select the **Custom** backup format.
5. Click **Backup** and check that it completes successfully.

## Database Restore

1. Create a new empty database in pgAdmin 4.
2. Right-click that database and select **Restore**.
3. Select the previously created Custom-format backup file.
4. Click **Restore** and check that it completes successfully.
5. Set `DB_URL` to the restored database before starting the app if its name differs.

## Database Security and Error Handling

- Account passwords are stored using BCrypt hashes.
- Spring Security provides authentication, role-based page access, and CSRF protection.
- Spring Data JPA uses bound query parameters instead of inserting user input into SQL.
- PostgreSQL credentials are configured through environment variables.
- User history reads and deletions check account ownership.
- Registration validates username format and password limits, including BCrypt's 72-byte limit.
- Database Admin forms validate edits and provide deletion confirmations and account-protection checks.
- Database failures are logged on the server and shown as readable errors; the history page offers a retry when loading fails.

## Database Testing

`DatabaseRecordServiceTest.java` contains six JUnit tests covering changed questions/answers, unchanged content, score recalculation, deletion of the last claim, and invalid verdicts.

From `backend/`, run in PowerShell:

```powershell
.\mvnw.cmd "-Dtest=DatabaseRecordServiceTest" test
```

Database error handling and history-page behavior also have JUnit tests. To run the complete suite:

```powershell
.\mvnw.cmd test
```

These unit tests use mocked dependencies. To check actual persistence, create a question through the application, restart the backend using the same database, and confirm that the question and claim results remain in history.

FEVER files remain in `database/FEVER/`; they are read from disk rather than imported into PostgreSQL. Evaluation reports last for the login session and are not stored in these tables.

## Connection problems

- **Database does not exist:** Create `hallucination_db` or correct `DB_URL`.
- **Connection refused:** Start the PostgreSQL server and check its host and port.
- **Password authentication failed:** Check `DB_USERNAME` and `DB_PASSWORD` in the terminal starting the app.
- **Demo login fails:** Run the complete schema against the database used by the app. Existing demo accounts keep their previous passwords.
