# Hallucination Detector - Database Documentation

## Database Requirements
- PostgreSQL 17 or 18
- pgAdmin 4
- PostgreSQL JDBC Driver
- Spring Data JPA
- Hibernate
  
The JDBC driver, JPA, and Hibernate dependencies are managed
through the backend pom.xml file.

## Database Setup

1. Install PostgreSQL and pgAdmin 4.
2. Open pgAdmin 4 and connect to your PostgreSQL server.
3. Create a database named hallucination_db.
4. Open the Query Tool for hallucination_db and run the provided schema.sql file if tables are not automatically created by the program.

## Database Configuration
The application connects to PostgreSQL using the following:
- Host: localhost
- Port: 5432
- Database: hallucination_db
- Username: postgres

Before running the backend set the database password with:

CMD: set DB_PASSWORD=YOUR_POSTGRES_PASSWORD
POWERSHELL: $env:DB_PASSWORD="YOUR_POSTGRES_PASSWORD"

## Database Tables
### 1. app_user

Stores registered accounts and account permissions.

| Column | Data Type | Description |
|---|---|---|
| id | BIGINT | Primary Key |
| username | VARCHAR(255) | Unique username |
| password_hash | VARCHAR(255) | BCrypt hashed password |
| role | VARCHAR(255) | USER, ADMIN, or DB_ADMIN |

### 2. saved_query

Stores submitted questions, AI generated answers,
verification scores, and question ownership.

| Column | Data Type | Description |
|---|---|---|
| id | BIGINT | Primary Key |
| question | TEXT | User-submitted question |
| answer | TEXT | Generated AI answer |
| created_at | TIMESTAMP | Creation timestamp |
| owner_id | BIGINT | Foreign Key referencing app_user |
| hallucination_score | DOUBLE PRECISION | Hallucination percentage |
| accuracy_score | DOUBLE PRECISION | Accuracy percentage |
| verification_coverage | DOUBLE PRECISION | Verification coverage percentage |
| supported_claims | INTEGER | Number of supported claims |
| contradicted_claims | INTEGER | Number of contradicted claims |
| unresolved_claims | INTEGER | Number of unresolved claims |

### 3. claim_result

Stores individual factual claims extracted from AI answers
and their verification results.

| Column | Data Type | Description |
|---|---|---|
| id | BIGINT | Primary Key |
| saved_query_id | BIGINT | Foreign Key referencing saved_query |
| claim_text | TEXT | Extracted factual claim |
| verdict | VARCHAR(255) | Verification verdict |
| evidence_source | TEXT | Source used during verification |
| explanation | TEXT | Explanation of the verdict |
| created_at | TIMESTAMP | Creation timestamp |

## Database Relationships

- One user can own multiple saved questions.
- One saved question can contain multiple claim results.
- The owner_id foreign key connects saved_query to app_user.
- The saved_query_id foreign key connects claim_result
  to saved_query.

## CRUD Operations

The application supports Create, Read, Update, and Delete
operations across all three core database tables.

## Database Backup

1. Open pgAdmin 4.
2. Right-click hallucination_db.
3. Select Backup.
4. Choose a destination filename.
5. Select the Custom backup format.
6. Click Backup.

## Database Restore

1. Create a new empty database in pgAdmin 4.
2. Right-click the new database.
3. Select Restore.
4. Select the previously created backup file.
5. Click Restore.
6. Configure DB_URL if using a different database name

## Database Security

- Passwords are stored using BCrypt hashing.
- Spring Security provides authentication and role-based access.
- Spring Data JPA uses parameterized database queries.
- Database credentials are configured through environment variables.
- Question history is restricted to the associated user account.
- Input validation and deletion confirmations are implemented.

## Database Testing

DatabaseRecordServiceTest.java contains six unit tests:
- Verification score recalculation.
- Clearing outdated verification results.
- Preserving unchanged verification results.
- Deleting claim results.
- Data consistency.
- Invalid verdict handling.

To run the test run the command:
mvnw.cmd -Dtest=DatabaseRecordServiceTest test
