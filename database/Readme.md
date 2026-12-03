# Database Setup

## Requirements

- Install PostgreSQL and ensure its server is running.
- Use pgAdmin 4 or PostgreSQL's `psql` command-line tool.
- Have the password chosen for the PostgreSQL `postgres` account during installation.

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

Adjust `18` to your PostgreSQL version and enter your PostgreSQL password when prompted. Skip the first command if the database already exists. On macOS/Linux, use `psql` instead of the full Windows executable path.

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

On macOS/Linux, use `export DB_PASSWORD="your-postgres-password"` and the same variable names for any overrides. Environment variables must be set again when using a new terminal.

## Demo application accounts

These are application logins created by `schema.sql`, separate from your PostgreSQL credentials:

| Role | Username | Password |
|---|---|---|
| User | `demo_user` | `DemoUser123!` |
| Admin | `admin_demo` | `AdminDemo123!` |
| Database Admin | `dbadmin_demo` | `DbAdminDemo123!` |

## Connection problems

- **Database does not exist:** Create `hallucination_db` or correct `DB_URL`.
- **Connection refused:** Start the PostgreSQL server and check its host and port.
- **Password authentication failed:** Check `DB_USERNAME` and `DB_PASSWORD` in the terminal starting the app.
- **Demo login fails:** Run the complete schema against the database used by the app. Existing demo accounts keep their previous passwords.
