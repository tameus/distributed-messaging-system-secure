# Distributed Messaging System

**Distributed Systems — Project 2 | Nova FCT, 2025/26**
**Authors:** Mateus Albergaria · Francisco Gututui

> A fault-tolerant, replicated messaging system built on top of a professor-provided skeleton, supporting REST and gRPC transports, ZooKeeper-based leader election, Zoho Mail integration, and inter-domain message delivery.

---

## Overview

This project implements a distributed messaging platform where users register on a domain server and exchange messages across domains. The system was designed to tolerate replica failures, maintain causal consistency between clients and servers, and enforce access control for all administrative operations.

The base skeleton (REST/gRPC interfaces, Hibernate persistence, Docker/Maven setup) was provided by the course instructors. **Everything described in the sections below was implemented by the students.**

---

## Architecture

```
                          ┌──────────────┐
                          │   Gateway    │  (REST proxy to Users + Messages)
                          └──────┬───────┘
                                 │
               ┌─────────────────┼─────────────────┐
               ▼                 ▼                 ▼
        ┌─────────────┐  ┌─────────────┐  ┌─────────────┐
        │  Users REST │  │  Users gRPC │  │ Messages *  │
        └─────────────┘  └─────────────┘  └─────────────┘

* Messages backends: JavaMessages (HSQLDB), ZohoMessages (Zoho Mail), RestReplicatedMessages (3 replicas)
```

Services discover each other via **UDP multicast** on `226.226.226.226:2266`. All admin-level communication between servers is protected by a shared secret.

---

## What Was Implemented

### 1. Primary/Secondary Replication with ZooKeeper

The messages service can run as a cluster of three replicas (`replica0`, `replica1`, `replica2`). Leader election is handled by ZooKeeper using ephemeral sequential znodes — the replica with the lowest znode index is the primary.

**Key components:**

- **`LeaderElection`** — connects to ZooKeeper, creates an ephemeral sequential znode, watches for membership changes, and promotes itself to primary if it holds the lowest index. When the primary detects a new secondary joining, it triggers a catch-up replay of the full operation log to bring the newcomer up to date.

- **`ReplicationManager`** — singleton that centralises all replication logic:
  - Assigns monotonically increasing sequence IDs (`sid`) to write operations, always ahead of the current `SyncPoint` version.
  - On a write: records the operation in an in-memory log, then fans it out to each secondary via a per-secondary single-threaded executor (guaranteeing FIFO delivery).
  - On a secondary applying an operation: updates the operation log and advances `SyncPoint`.

- **`ReplicatedOperation`** — serialisable record of a write operation, carrying its type (`POST_MESSAGE`, `DELETE_MESSAGE`, `REMOTE_POST_MESSAGE`, `REMOTE_DELETE_MESSAGE`, `REMOVE_FROM_INBOX`, `REMOVE_USER_INBOX`), sequence ID, and all parameters needed to replay it deterministically without calling external services.

- **`RestReplicatedMessagesResource`** — overrides every write method: secondary requests are redirected to the primary via HTTP 307; primary executes the operation, records it, and replicates. Read methods wait on `SyncPoint.waitForVersion(N)` when the client sends a version header, ensuring reads do not return stale data.

- **`VersionHeaderHandler`** — JAX-RS `ContainerRequestFilter` + `ContainerResponseFilter` that reads the `X-MESSAGES-VERSION` header from incoming requests into a `ThreadLocal<Long>` and writes the current version back in every response. This enables causal consistency across replicas transparently, without changes to the REST interface.

**Failure model:** reads always work; writes return 503 during a leader transition. Once a new primary is elected, writes resume automatically.

---

### 2. Inter-Domain Deduplication

When a message is sent to a user in a remote domain, every replica of the local domain independently forwards it (because each replica may become primary). To avoid duplicates at the destination:

- The message ID encodes the origin domain and its local sequence number (`domain+sid`).
- Each replica maintains a `maxSidPerDomain` map. An incoming `remotePostMessage` is discarded if its `sid` is ≤ the highest already seen from that domain; otherwise it executes and updates the map.
- The `originDomain`/`originSid` pair is included in the `ReplicatedOperation` so all replicas of the destination domain share the same deduplication state.

---

### 3. Security

**Transport layer — TLS everywhere:**
All communication is encrypted. REST servers bind with `SSLContext.getDefault()`, loading a per-server keystore (`.ks`) configured via JVM system properties. gRPC servers use Netty's `SslContextBuilder` with a `KeyManagerFactory` loaded from the same keystore format, passing the resulting `SslContext` to `NettyServerBuilder`. Clients use a shared truststore to verify server certificates. This means no traffic between any two nodes — users, messages, gateway, or replicas — travels in plaintext.

**Application layer — shared secret for admin endpoints:**
All administrative endpoints (used exclusively for server-to-server communication) are additionally protected by a configurable shared secret.

- **`SharedSecret`** — holds the secret value (default: `sd2526-secret-68195-68433`), configurable at startup via `-secret <value>` on any server's command line without conflicting with positional arguments.

- **`AdminSecretFilter`** — JAX-RS `ContainerRequestFilter` registered on every REST server. It inspects the `X-ADMIN-SECRET` header on any request whose path contains `admin` and responds with `403 Forbidden` if the header is absent or incorrect.

- **gRPC** — the admin proto messages (`admin-messages.proto`, `admin-users.proto`) include a `string secret` field. The gRPC client sets it to `SharedSecret.VALUE`; the controller verifies it and returns `PERMISSION_DENIED` on mismatch.

- **REST clients** — `RestAdminMessagesClient`, `RestAdminUsersClient`, and `RestReplicationClient` all inject the `X-ADMIN-SECRET` header automatically.

---

### 4. Zoho Mail as a Message Store

`ZohoMessages` implements the full `Messages` and `AdminMessages` interfaces using **Zoho Mail** as a persistent backend instead of a local database:

- Each message is stored as an email: the message ID is the email **subject**; the full JSON-serialised `Message` object is the email **body**.
- Retrieval searches the inbox for a matching subject, then fetches and deserialises the body.
- Deletion uses the Zoho API with `expunge=true`, permanently removing the email (bypassing Trash).
- `Zoho` manages OAuth 2.0 token refresh transparently via `ZohoTokenManager`, caching the account ID, inbox folder ID, and mailbox address to minimise API calls.
- On startup, the server can optionally clear the entire inbox (`deleteAllEmails`) for a clean test run.

---

### 5. TTL-Based Service Discovery Eviction

`Discovery` uses UDP multicast for service announcement. The implementation adds **TTL-based eviction**: each received URI is timestamped in a `lastSeen` map. A background daemon thread runs every second and removes any URI not re-announced within 3.5 seconds. This ensures that client-side URI caches automatically drop servers that have crashed or left the network, without requiring any explicit deregistration.

---

## Technology Stack

| Layer | Technology |
|---|---|
| Transport | REST (JAX-RS / Jersey), gRPC (proto3) |
| Persistence | HSQLDB via Hibernate ORM |
| External storage | Zoho Mail (OAuth 2.0) |
| Coordination | Apache ZooKeeper |
| Discovery | UDP multicast |
| Containerisation | Docker + Docker Compose |
| Build | Maven (Shade, Protoc, Docker plugins) |

---

## Project Structure

```
sd2526.trab1sol.v1-main/src/sd2526/trab/
├── api/                        # Domain models (Message, User) and Java interfaces
├── impl/
│   ├── discovery/              # Multicast discovery with TTL eviction
│   ├── grpc/                   # gRPC clients, controllers, generated stubs
│   ├── java/servers/           # Core service logic (JavaMessages, JavaUsers, ZohoMessages)
│   ├── replication/            # ReplicationManager, ReplicatedOperation, VersionHeaderHandler
│   ├── rest/
│   │   ├── clients/            # REST clients (admin, replication, users, messages)
│   │   └── servers/            # REST resources and servers (including replicated + Zoho)
│   ├── utils/                  # SharedSecret, SyncPoint, JSON, Sleep, IP
│   ├── zoho/                   # Zoho API client and OAuth token management
│   └── zookeeper/              # LeaderElection
```

---

*Nova FCT — Distributed Systems, 2025/26*
