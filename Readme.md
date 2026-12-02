# Hallucination Detection System

A Java Spring Boot web app that uses Gemini to answer questions and checks claims against Wikipedia excerpts. PostgreSQL stores accounts, question history, and claim results.

# Requuirements and library dependencies
Install these below:
- JDK 17
- PostgreSQL 16, 17, or 18
- A Gemini API key and an internet connection (the app calls GEMINI and Wikipedia)

Maven does not need to be installed. The project includes the Maven Wrapper (mvnw/mvnw.cmd) and every Java library below is declared in backend/pom.xml and downloaded automatically on the first run:

- Spring Boot 4.1.1: Web MVC, Thymeleaf (HTML templates), Spring Data JPA with Hibernate, Spring Security
- PostgreSQL JDBC driver

# Database configuration
1. Create an empty database named hallucination_db:
CREATE DATABASE hallucination_db;

2. Create the tables and demo accounts by running database/schema.sql. From a terminal:
psql -U postgres -d hallucination_db -f database/schema.sql

Open the Query Tool on hallucination_db, load database/schema.sql, and run it. If you skip this step, the app creates the tables itself on the first start but the test accounts below will not exist.

3. Tell the app how to connect, using environment variables:

|   Variable     |                    Default                         |    Meaning                 |
|----------------|----------------------------------------------------|----------------------------|
| DB_PASSWORD    | none                                               | Your PostgreSQL password   |
| DB_USERNAME    | postgres                                           | PostgreSQL user            |
| DB_URL         | jdbc:postgresql://localhost:5432/hallucination_db  | JDBC URL                   |
| GEMINI_API_KEY | none                                               | Your Gemini API Key        |


## Run locally

1. Install JDK 17 and PostgreSQL, then complete the Database configuration steps above.
2. Unzip the project and open the extracted folder in VS Code.
3. Run the commands below from the project root using your local PostgreSQL password and Gemini API key.

-- For Windows PowerShell --

- $env:DB_PASSWORD = "your-postgres-password"
- $env:GEMINI_API_KEY = "your-gemini-api-key"
- cd backend
- .\mvnw.cmd spring-boot:run

-- For macOS/Linux --

- export DB_PASSWORD="your-postgres-password"
- export GEMINI_API_KEY="your-gemini-api-key"
- cd backend
- ./mvnw spring-boot:run

4. Open http://localhost:8080

The app defaults to localhost:5432/hallucination_db and the PostgreSQL user postgres. Set DB_URL or DB_USERNAME if your setup differs. 

# Test login credentials

These accounts are created by database/schema.sql
  
|       Role     |    Username  |    Password    |
|----------------|--------------|----------------|
| User           | demo_user    | DemoUser123!   |
| Admin          | admin_demo   | AdminDemo123!  |
| Database Admin | dbadmin_demo | DbAdminDemo123!|

Note: You can also create your own account on the Register page.

## Main features

- User — Create an account, submit a question, view claim verdicts and evidence, and manage your own question history.
- Admin — View verification statistics, Gemini configuration status, and run the saved-evidence FEVER diagnostic.
- Database Admin — Browse and manage saved questions and user records.

To try verification, ask “Why does binary search require a sorted list?” and click Show Evidence. Coverage shows how many claims received a definite verdict. The hallucination score shows the percentage of those claims that were contradicted.

## Admin evaluation

Sign in as an Admin, open Manage Datasets, and click Run Evaluation. Java checks 14 reviewed claims against saved Wikipedia reference summaries and displays expected versus predicted labels. Six additional cases need review and are excluded from scoring. No Gemini key or internet connection is needed for this evaluation; the application still requires its normal PostgreSQL setup for login.

Keep the complete database/FEVER folder beside backend. The latest report lasts for the current login session and is not saved to the database. This small general-knowledge diagnostic is not an official FEVER score or a measure of CS-domain accuracy. See (database/FEVER/fever_sample_20_evidence.README.md) for provenance and limitations.
