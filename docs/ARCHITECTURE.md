# Architecture

```mermaid
flowchart LR
    User[Owner or supervisor] --> React[React workspace]
    React -->|Same-origin REST and bearer JWT| MVC[Spring MVC controllers]
    MVC --> Services[Domain rules and transactions]
    Services -->|JPA employee lock and parameterized JDBC| PG[(PostgreSQL)]
    Services -->|Authenticated aggregate requests| Flask[Flask analytics]
    Flask --> Metrics[Pandas and NumPy]
```

Nginx serves the Compose frontend and proxies API calls. Vite performs the same proxy during native development. PostgreSQL and Flask use the Compose network. Spring Boot is authoritative for workforce and money. Flask has no database credentials and returns aggregate metrics and review flags.

Business packages group handlers and business rules by feature. Small modules share request handling and orchestration where it keeps transactions and permission checks visible. JDBC queries map explicit projections to API responses. JPA provides the pessimistic employee lock used by attendance, rates, payments and adjustments.

### Authentication

Login uses BCrypt, an account lockout, and a bounded in-process source throttle. Java signs one-hour JWTs and checks each token against a session row and the current account role. Logout and owner-managed password resets revoke sessions server-side. The browser keeps the token in memory. A refreshed browser signs in again. Local storage contains theme and language preferences.

### Work capture

```mermaid
flowchart LR
    A[Manual session or clock-out] --> B[Lock employee]
    B --> C[Check date, minutes and overlaps]
    C --> D[Resolve and store the hourly rate]
    D --> E[Save completed session]
    E --> F[Append wage credit]
    F --> G[Mark attendance and record audit]
```

The completed session, wage credit and audit record commit together. Clock-in stores an open session with no financial entry. The core API remains usable if Flask is unavailable.

### Offline work

The production service worker caches public static assets. It bypasses API requests. A signed-in browser can store completed-session drafts in IndexedDB, scoped to the farm and user account. Reconnect sync uses the same session API and UUID as the normal workflow. Rejected drafts remain available for review. The access token stays in memory, so reconnect and sign in again after a reload to manage the queue.
