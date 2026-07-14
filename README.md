# Simple Banking Transaction Management System

A production-style, console-based banking transaction engine built with **Core Java 17**, **Maven**, **Jackson**, and **JUnit 5**. No Spring, no database, no GUI.

---

## Table of Contents
1. [Project Overview](#project-overview)
2. [Technology Stack](#technology-stack)
3. [Prerequisites](#prerequisites)
4. [Project Structure](#project-structure)
5. [Architecture](#architecture)
6. [Domain Model](#domain-model)
7. [Collection & Data Structure Choices](#collection--data-structure-choices)
8. [Transaction Processing Flow](#transaction-processing-flow)
9. [Concurrency Strategy](#concurrency-strategy)
10. [Deadlock Prevention](#deadlock-prevention)
11. [JSON Persistence Strategy](#json-persistence-strategy)
12. [Data Consistency Limitations](#data-consistency-limitations)
13. [Technical Debt](#technical-debt)
14. [Time Complexity Analysis](#time-complexity-analysis)
15. [Java 17 Concepts Demonstrated](#java-17-concepts-demonstrated)
16. [Setup & Running](#setup--running)
17. [Maven Commands](#maven-commands)
18. [Running Tests](#running-tests)
19. [Sample Console Flow](#sample-console-flow)

---

## Project Overview

This system simulates the core transaction behaviour of a digital payment application from a back-end processing perspective. It correctly manages:

- **Customers** — registration, search, validation
- **Bank Accounts** — savings and current, open/close lifecycle
- **Deposits, Withdrawals, Transfers** — with full concurrency control
- **Transaction History** — immutable records, failed attempts included
- **Transaction Queries** — filter, sort, group, aggregate
- **Banking Reports** — totals, top transactions, daily counts
- **JSON Persistence** — all data survives application restart
- **Idempotency** — duplicate request IDs return the original result
- **Concurrent Processing** — thread-pool with per-account locking

---

## Technology Stack

| Component | Technology |
|---|---|
| Language | Java 17 |
| Build | Maven 3.x |
| JSON | Jackson 2.17.1 + JavaTimeModule |
| Unit Tests | JUnit 5.10.2 |
| Persistence | JSON files via Java NIO |
| Concurrency | `ExecutorService`, `CompletableFuture`, `ReentrantLock` |

---

## Prerequisites

- **Java 17** (JDK, not JRE)
- **Maven 3.8+**
- **Visual Studio Code** with the [Extension Pack for Java](https://marketplace.visualstudio.com/items?itemName=vscjava.vscode-java-pack)

---

## Project Structure

```
banking-system/
├── pom.xml
├── README.md
├── db/                             ← Auto-created on first run
│   ├── customers.json
│   ├── accounts.json
│   ├── transactions.json
│   └── metadata.json
└── src/
    ├── main/java/com/bank/
    │   ├── Main.java               ← Entry point + console menu
    │   ├── model/
    │   │   ├── Customer.java       ← Record (immutable)
    │   │   ├── BankAccount.java    ← Sealed abstract class
    │   │   ├── SavingsAccount.java ← Permitted subtype
    │   │   ├── CurrentAccount.java ← Permitted subtype
    │   │   ├── Transaction.java    ← Record (immutable)
    │   │   ├── TransactionRequest.java
    │   │   └── enums/              ← AccountType, AccountStatus,
    │   │                              TransactionType, TransactionStatus
    │   ├── service/
    │   │   ├── CustomerService.java
    │   │   ├── AccountService.java
    │   │   ├── TransactionService.java
    │   │   ├── TransactionQueryService.java
    │   │   └── ReportService.java
    │   ├── repository/
    │   │   ├── Repository.java     ← Generic interface
    │   │   ├── CustomerRepository.java
    │   │   ├── AccountRepository.java
    │   │   ├── TransactionRepository.java
    │   │   └── MetadataRepository.java
    │   ├── exception/              ← 9 custom exceptions
    │   ├── validation/
    │   │   ├── CustomerValidator.java
    │   │   └── MoneyValidator.java
    │   └── util/
    │       ├── JsonUtil.java
    │       ├── PersistenceCoordinator.java
    │       ├── AccountLockManager.java
    │       ├── IdGenerator.java
    │       ├── ConsoleInput.java
    │       └── TransactionFilter.java  ← Functional interface
    └── test/java/com/bank/
        ├── service/
        │   ├── CustomerServiceTest.java
        │   ├── AccountServiceTest.java
        │   └── TransactionServiceTest.java
        └── util/
            └── MoneyValidatorTest.java
```

---

## Architecture

The application uses a **layered architecture**:

```
Console (Main.java)
    │
    ▼
Service Layer (business rules)
    │
    ▼
Repository Layer (persistence)
    │
    ▼
JSON Files (db/*.json)
```

**Key principle:** No business logic in `Main.java`. No persistence logic in service classes.

---

## Domain Model

### Customer (Record)
A Java `record` enforces immutability. Email is normalized to lowercase at construction. Customer ID format: `CUSxxx` (e.g. `CUS001`).

### BankAccount (Sealed Abstract Class)
`sealed abstract class BankAccount permits SavingsAccount, CurrentAccount`

Sealing prevents uncontrolled subclassing and enables exhaustive switch expressions. Jackson's `@JsonTypeInfo` / `@JsonSubTypes` embed `accountType` in JSON so deserialization reconstructs the correct subtype without a custom deserializer.

**Money rule:** All monetary values use `BigDecimal` with scale 2 and `RoundingMode.HALF_UP`. `double` and `float` are never used for money. Comparison always uses `compareTo()`.

### Transaction (Record)
Immutable. Written once. `sourceAccountNumber` is `null` for deposits. `destinationAccountNumber` is `null` for withdrawals. `failureReason` is `null` for successful transactions.

**Date-time strategy:** `LocalDateTime` in system timezone. For multi-region production use, `Instant` + explicit timezone handling would be required.

---

## Collection & Data Structure Choices

| Data | Structure | Reason |
|---|---|---|
| Customer store | `LinkedHashMap<String, Customer>` | O(1) lookup; preserves registration order for display |
| Account store | `ConcurrentHashMap<String, BankAccount>` | O(1) concurrent reads without global lock |
| Transaction history | `CopyOnWriteArrayList<Transaction>` | Safe concurrent iteration; snapshot semantics |
| Transaction ID index | `ConcurrentHashMap<String, Transaction>` | O(1) idempotency lookup |
| Account locks | `ConcurrentHashMap<String, ReentrantLock>` | O(1) lock retrieval; lock-free map access |
| Pending tx queue | `LinkedBlockingQueue<TransactionRequest>` | Producer/consumer decoupling for async demo |

---

## Transaction Processing Flow

### Deposit
1. Validate amount (`MoneyValidator`)
2. Look up account (`AccountRepository` — O(1))
3. Pre-lock status check
4. Acquire `ReentrantLock` for account
5. Recheck status inside critical section
6. Snapshot balance for rollback
7. `account.credit(amount)`
8. Build `Transaction(SUCCESS)`
9. `PersistenceCoordinator.persistSingleAccountOperation(...)` — writes accounts.json then transactions.json; rolls back in-memory balance if either write fails
10. Release lock

### Withdrawal
Identical flow with `account.debit(amount)` and a balance sufficiency check before debit.

### Transfer
1. Validate amount
2. Reject same-account transfer
3. Look up both accounts
4. Pre-lock status checks
5. **Acquire locks in lexicographic order** (deadlock prevention)
6. Recheck both statuses inside critical section
7. Recheck sender balance
8. Snapshot both balances
9. `sender.debit(amount)` + `receiver.credit(amount)`
10. Build `Transaction(SUCCESS)`
11. `PersistenceCoordinator.persistTransferOperation(...)` — both balances rolled back on failure
12. Release both locks in reverse order

---

## Concurrency Strategy

- **Per-account `ReentrantLock`** managed by `AccountLockManager` (backed by `ConcurrentHashMap`)
- **No global lock** — operations on different accounts are fully parallel
- **`ExecutorService`** (fixed thread pool, size = max(2, CPU cores)) processes async requests
- **`CompletableFuture`** wraps each async submission for result handling
- **`LinkedBlockingQueue`** holds pending `TransactionRequest` objects
- `try-finally` guarantees locks are always released even on exceptions

---

## Deadlock Prevention

When a transfer requires two locks, they are **always acquired in lexicographic order of account number**:

```java
// AccountLockManager.acquireInOrder(accA, accB)
if (accountNumberA.compareTo(accountNumberB) <= 0) {
    return new ReentrantLock[]{ lockA, lockB };
} else {
    return new ReentrantLock[]{ lockB, lockA };
}
```

This eliminates the classic circular-wait condition. A concurrent A→B transfer and a B→A transfer will both attempt to acquire the lock for the lexicographically smaller account number first — only one proceeds while the other waits cleanly.

---

## JSON Persistence Strategy

**Safe write (write-then-replace):**
1. Serialize collection to memory
2. Write bytes to a `.tmp` sibling file
3. Attempt `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`
4. Fall back to non-atomic `REPLACE_EXISTING` if filesystem rejects atomic move
5. Clean up `.tmp` file in `finally` block

This strategy ensures the primary JSON file is only replaced once the full payload is safely on disk. A JVM crash mid-write leaves the `.tmp` file (orphaned, harmless) and the original primary file intact.

**Account number generation:** Counters (`savingsAccountCounter`, `currentAccountCounter`) are persisted in `metadata.json` and loaded on startup into `AtomicLong`. This survives restarts and is thread-safe within a single JVM.

**Idempotency:** Each `TransactionRequest` has a UUID `requestId`. Processed request IDs are stored in `metadata.json` under `processedRequests`. If a request ID is seen again, the original transaction is returned without re-applying any money movement.

---

## Data Consistency Limitations

> **JSON files are not a transactional database.**

The application makes the best effort within this constraint:

| Risk | Mitigation |
|---|---|
| Partial write (accounts written, transactions not) | `PersistenceCoordinator` rolls back in-memory balance if transaction persist fails. Account file may be briefly inconsistent with transaction file after JVM crash. |
| Two JVM processes against same `db/` directory | In-memory `ReentrantLock` does not protect cross-process access. Concurrent external processes could corrupt files. **Never run two instances against the same `db/` directory.** |
| Large transaction history in memory | All transactions are loaded into `CopyOnWriteArrayList` at startup. Performance degrades with millions of records. Production solution: paginated database queries. |

---

## Technical Debt

| # | Risk | Limitation | Mitigation | Production Solution |
|---|---|---|---|---|
| 1 | JSON is not a DB | No ACID, no WAL | PersistenceCoordinator + rollback | PostgreSQL / MySQL |
| 2 | Multi-file partial writes | Crash between 2 file writes | Rollback on persist failure | Single WAL file |
| 3 | JVM-scoped locks only | Cross-process race conditions | Single-instance deployment | Redis distributed locks |
| 4 | Full collection rewrites | O(n) write per transaction | Acceptable at demo scale | Append-only DB with indexes |
| 5 | No DB indexing | O(n) search | In-memory HashMap for ID lookup | Database indexes |
| 6 | Memory-bound history | All tx loaded at startup | CopyOnWriteArrayList snapshot | Paginated DB queries |
| 7 | No authentication | Any caller can access any account | Out of scope for this system | JWT / OAuth2 |
| 8 | No encryption at rest | JSON files are plaintext | N/A for demo | AES-256 file encryption |
| 9 | No audit signing | Transaction records are mutable on disk | Immutable records in app | Blockchain / WORM storage |
| 10 | Single currency | No multi-currency support | Documented limitation | ISO 4217 currency model |
| 11 | BigDecimal scale simplified | Fixed 2 decimal places | Explicit rounding strategy | Configurable currency scale |
| 12 | No distributed transactions | Single-node only | N/A for demo | Saga pattern / 2PC |

---

## Time Complexity Analysis

| Operation | Structure | Complexity | Reason |
|---|---|---|---|
| Customer lookup by ID | `LinkedHashMap` | O(1) avg | Hash-based lookup |
| Account lookup by number | `ConcurrentHashMap` | O(1) avg | Hash-based lookup |
| Account lock retrieval | `ConcurrentHashMap` | O(1) avg | `computeIfAbsent` |
| Transaction ID lookup | `ConcurrentHashMap` | O(1) avg | Idempotency index |
| View all transactions | `CopyOnWriteArrayList` | O(n) | Full iteration |
| Filter transactions | Stream + predicate | O(n) | Single pass |
| Sort by amount/date | Stream `.sorted()` | O(n log n) | Merge sort |
| Largest transaction | Stream `.max()` | O(n) | Single pass |
| Top 5 transactions | Sort + `.limit(5)` | O(n log n) | Sort full list then truncate |
| Group transactions | `Collectors.groupingBy` | O(n) | Single pass hash grouping |
| Total calculation | `reduce(BigDecimal::add)` | O(n) | Single pass reduction |
| Transaction per day | `Collectors.groupingBy + counting` | O(n) | Single pass |

---

## Java 17 Concepts Demonstrated

| Concept | Where Used |
|---|---|
| Records | `Customer`, `Transaction` |
| Sealed Classes | `BankAccount permits SavingsAccount, CurrentAccount` |
| Pattern Matching (`instanceof`) | `AccountService`, service layer type checks |
| Switch Expressions | `IdGenerator`, `AccountService.openAccount`, `Main.runMenuLoop` |
| Text Blocks | `ReportService.generateReport`, `Main.printBanner/printMenu` |
| `Optional` | All repository `findById` methods; service lookup methods |
| Streams + Collectors | Entire `TransactionQueryService` and `ReportService` |
| Lambda Expressions | Filters, comparators, executor thread factory |
| Functional Interface | `TransactionFilter` with `and`, `or`, `negate` |
| Generics | `Repository<ID, T>` interface |
| Custom Exceptions | 9 domain-specific exceptions with hierarchy |
| `ReentrantLock` | Per-account locking in `AccountLockManager` |
| `ConcurrentHashMap` | Account store, lock map, transaction ID index |
| `CopyOnWriteArrayList` | Thread-safe transaction history |
| `ExecutorService` | Fixed thread pool for async transaction processing |
| `CompletableFuture` | Async result handling in concurrent demo |
| `LinkedBlockingQueue` | Pending transaction request queue |
| `Comparator` | `TransactionQueryService` sort methods |
| `BigDecimal` | All monetary values; `compareTo` everywhere |
| `LocalDateTime` | Transaction timestamps |
| Regular Expressions | Customer validation (email, phone, ID format) |
| Java NIO (`Path`, `Files`) | Safe file write, atomic move |
| Encapsulation | Private fields, controlled mutation through methods |
| Inheritance | `SavingsAccount`, `CurrentAccount` extend `BankAccount` |
| Abstraction | `BankAccount` abstract class, `Repository<ID,T>` interface |
| Polymorphism | `getAccountType()` resolved at runtime |

---

## Setup & Running

### Verify Java Version
```bash
java -version
```
Expected output: `openjdk version "17.x.x" ...`

### Verify Maven Version
```bash
mvn -version
```
Expected: Maven 3.8+

### Install Java 17 (macOS)
```bash
brew install openjdk@17
```

Or download from: https://adoptium.net/

### Open in Visual Studio Code
1. Open VS Code
2. File → Open Folder → select `banking-system/`
3. Install **Extension Pack for Java** if prompted
4. VS Code will auto-detect the Maven project

---

## Maven Commands

```bash
# Compile only
mvn clean compile

# Run the application
mvn exec:java

# Run tests
mvn test

# Build a fat runnable JAR
mvn clean package

# Run the fat JAR directly
java -jar target/banking-system.jar
```

---

## Running Tests

```bash
mvn test
```

Tests use `@TempDir` — they write to temporary directories and **never touch** the production `db/` directory.

Test classes:
- `CustomerServiceTest` — 9 tests (registration, duplicates, validation, search)
- `AccountServiceTest` — 7 tests (open, close, uniqueness, zero/non-zero balance)
- `TransactionServiceTest` — 13 tests (deposit, withdraw, transfer, concurrency, idempotency, persistence reload)
- `MoneyValidatorTest` — 6 tests (null, zero, negative, precision)

---

## Sample Console Flow

```
╔══════════════════════════════════════════════════════════╗
║       Simple Banking Transaction Management System       ║
║              Core Java 17  |  File-Backed JSON           ║
╚══════════════════════════════════════════════════════════╝

  ── MAIN MENU ──
  Enter choice: 1

  ── ADD CUSTOMER ──
  Customer ID (e.g. CUS001) : CUS001
  Full name                 : Roshan Shetty
  Email address             : roshan@example.com
  Phone number              : 9876543210

  ✓ Customer registered successfully:
  [CUS001] Roshan Shetty | roshan@example.com | 9876543210

  Enter choice: 5

  ── OPEN ACCOUNT ──
  Customer ID       : CUS001
  Account type: 1 = SAVINGS  2 = CURRENT
  Select type       : 1

  ✓ Account opened successfully:
  [SAV00000001] SAVINGS | Customer: CUS001 | Balance: ₹ 0.00 | Status: ACTIVE | Created: 2026-07-14

  Enter choice: 9

  ── DEPOSIT MONEY ──
  Account number: SAV00000001
  Amount        : ₹ 5000.00

  ✓ Transaction SUCCESSFUL
  Transaction ID : d4f8e2a1-...
  Amount         : ₹ 5,000.00
  Time           : 2026-07-14 13:45:22

  Enter choice: 19

  ── SHUTDOWN ──
  Stopping transaction processing...
  Flushing data to storage...
  ✓ Data saved.

  ╔══════════════════════════════════════════╗
  ║  Thank you for using the Banking System  ║
  ║  Goodbye!                                ║
  ╚══════════════════════════════════════════╝
```
