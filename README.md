# Centralized Peer-to-Peer Lyrics Sharing System

This repository contains a from-scratch implementation of a simple peer-to-peer (P2P) lyrics sharing network for the Cloud Computing course (CSEN 241). The system is intentionally built without modern frameworks or high-level networking abstractions to emphasize socket programming, protocol design, and basic distributed systems concepts.

The application shares text lyrics by song name between clients (not audio files). A central server maintains a directory of which clients can serve which songs. Actual lyrics content is transferred directly, peer-to-peer, between clients.

## Big Picture

- Goal: Build a minimal centralized peer-to-peer lyrics sharing network that demonstrates:
  - Direct client‑to‑client data transfer (data plane)
  - A central coordination service for discovery (control plane)
  - A simple, explicit text protocol over TCP sockets (no frameworks)

- High‑Level Roles
  - Directory Server (control plane)
    - Tracks availability: which client serves which song name
    - Answers “who has X?” queries with a random source
    - Accepts registrations and removals of client sources for songs
  - Client (control + data)
    - Connects to the directory server to issue requests
    - Runs an embedded file server to serve files to peers
    - Stores received files locally so it can serve them onward

- Architecture (control vs data paths)

  Control traffic (registration, lookup, deregistration) flows between each client and the central directory server. Data traffic (actual file content) flows directly between clients’ embedded file servers.

  ```
  +-----------+        control        +------------------+
  |   Client  | <-------------------> |  DirectoryServer |
  |  (CLI)    |                       |  (registry)      |
  | +FileSrv  |        data           +------------------+
  +-----------+ <-------------------> +-----------+
                (peer-to-peer)         | Client   |
                                       | +FileSrv |
                                       +-----------+
  ```

- Core Operations (client’s perspective)
  - put("Song", ip, port): “I can serve lyrics for this song at my ip:port.”
  - get("Song"): “Who can serve these lyrics?” → connect to that peer and download
  - delete("Song", ip, port): “Remove me as a source for this song’s lyrics.”

- Protocol Style
  - Client sends a single text command string to the server via TCP (UTF‑8)
  - Server validates and responds with a short sequence of booleans/strings
  - For get, the server replies with a random available peer if one exists
  - For put/delete, the server acknowledges, checks membership, and applies the update

- No external libraries or frameworks
  - Sockets via `java.net.*`, streams via `java.io.*`
  - Custom hash table for the directory (no `HashMap`/`ConcurrentHashMap`)

## End-to-End Flows

- Startup
  1) Server starts, binds a random available port, prints its IP:port
  2) Client starts, connects to the server’s IP:port
  3) Each client also starts a local file server on a random available port and prints its IP:port (used in `put` and `delete`)

- put
  1) Client sends: `put("Song", <client_file_server_ip>, <client_file_server_port>);`
  2) Server acknowledges, checks if this client is already a source for that song
  3) If not present, server records `<ip:port>` under the song
  4) Client ensures a local lyrics file exists for the song and is ready to be served

- get
  1) Client sends: `get("Song");`
  2) Server acknowledges and replies whether the song exists in the directory
  3) If found, server returns a random `<ip:port>` of a peer serving it
  4) Client connects directly to that peer's file server to request the lyrics
  5) Client stores the received lyrics locally and can now serve them to others

- delete
  1) Client sends: `delete("Song", <client_file_server_ip>, <client_file_server_port>);`
  2) Server acknowledges and checks if that client is a listed source
  3) If yes, server removes the client from the song’s source set
  4) Client deletes the local lyrics file copy

## Assignment Requirements (Summary)

This project implements a peer-to-peer sharing system in plain Java as part of a Cloud Computing assignment. For the complete specification, refer to the official assignment handout. In brief, the solution adheres to these constraints:

- No modern frameworks or third-party libraries; use raw sockets and streams
- IPv4 addressing and validated port ranges
- Central coordination (server) for discovery; peer-to-peer transfer of content
- Text command protocol (`get`, `put`, `delete`) and an interactive client mode

## Scenarios

- First publisher: A song is first introduced via `put`; directory creates entry
- Multiple sources: Several clients `put` the same song; server returns a random source
- Duplicate put: Re‑registering the same `<ip:port>` for a song is detected and ignored
- Lookup miss: `get` for a non‑existent song returns “not found”
- Source leaves: `delete` removes a client from the source set; entry is dropped when no sources remain
- Peer unavailable: `get` may return an offline peer; the client fails that attempt without crashing
- Invalid inputs: Server/client validate command shapes, IPs, and ports, and reject malformed requests

## Design Highlights

- Directory Server: Custom Hash Table (by song name)
  - Buckets: singly/doubly‑linked list of nodes (one node per song)
  - Node: song name + set of source strings (`"ip:port"`)
  - Hashing: MD5 of song name → integer bucket index
  - `getRandomSource`: choose uniformly among current sources for a song

- Client + Embedded File Server
  - Client process owns both the control‑plane client and the data‑plane file server
  - File server listens on `InetAddress.getLocalHost()` at a random port
  - Files stored under `/tmp/xdgcache-<user>/<ClientName>/SongName.txt` with permissive mode
  - Peer requests send the song name; the file server replies with the lyrics content or a friendly error string

- Protocol (at a glance)
  - Commands: `get("Name");`, `put("Name", a.b.c.d, 12345);`, `delete("Name", a.b.c.d, 12345);`
  - Strict formatting (quotes around the name, commas, semicolon)
  - Server responses: small sequences of booleans/strings (ack, exists?, success?, peer `ip:port`)

## Build & Run (Quick Start)

1) Compile
   - `make` (compiles `.java` → `.class` and creates the `P2` runner script)

2) Start the Directory Server
   - `./P2`
   - Note the printed `server IP` and `port`

3) Start one or more Clients
   - `java Client <name> <server_ip> <server_port>`
   - Example interactive commands:
     - `put("SongA", <your_file_server_ip>, <your_file_server_port>);`
     - `get("SongA");`
     - `delete("SongA", <your_file_server_ip>, <your_file_server_port>);`

Platform note: The file server uses a Unix‑style base directory `/tmp/xdgcache-<user>`. On non‑Unix systems, Java resolves `/tmp` under the current drive (e.g., `C:\tmp\...`) and creates it if needed.

## Repository Layout

- `Server.java` - Directory server, request handlers, custom hash table
- `Client.java` - Client CLI, embedded file server, request makers/handlers
- `Makefile` - Build script and small runner (`P2`) for the server

## Assumptions & Constraints

- IPv4 addresses only; ports must be in `[1024, 65535]`
- Plain TCP sockets and data streams (`DataInputStream`/`DataOutputStream`)
- No third-party libraries; no high-level frameworks
- Per-bucket locking (ReentrantLock) protects add/delete/lookups that iterate or mutate sets; simple read helpers may observe transient state under contention
- Random selection for a source in `get` to spread load among peers

 
## Server Internals

The server maintains a directory of lyrics sources using a custom hash table and services client requests over TCP.

Purpose and Responsibilities
- Track, per song name, which clients can currently serve the lyrics
- Answer lookups with a random available source to spread requests
- Support registration (put) and deregistration (delete) of sources

Data Model
Each unique song name is represented by a node with a set of sources. A source is stored as a string in the form "ip:port". Nodes are linked in a bucket’s doubly‑linked list. Buckets live in a fixed‑size array owned by the hash table container.

Hashing Strategy
The server computes MD5 over the song name, sums the unsigned bytes, and takes modulo the table capacity to select a bucket. The initial capacity is 7 (derived from 2^(2k+1)-1 with k=1). The table supports resizing via `resize()`, which rehashes nodes into a larger capacity when used.

Operations
- Lookup: check whether a song exists and whether a specific source is registered
- Add: create the bucket and node on demand; insert the source into the node’s set
- Delete: remove the source; if a node has no sources left, remove the node from its bucket
- Choose Source: return a uniformly random "ip:port" from the node’s set

Request Handling
The server accepts a control connection per client. For each received text command (get/put/delete), it spawns a handler that writes a short, structured response: an initial acknowledgment boolean, followed by operation‑specific flags and (for get) a peer string. When the client sends `exit`, the connection is closed.

Concurrency and Resizing Notes
Multiple client connections operate concurrently. Per-bucket ReentrantLocks guard node creation/removal and set iteration/mutation. The `resize()` method rehashes nodes into a larger table to reduce bucket clustering when applied.

 


## Client Internals

The client provides a CLI for issuing control requests and runs a local file server to share lyrics with peers.

Startup Flow
On launch, the client validates arguments `<name> <server_ipv4> <server_port>`, connects to the server via TCP, and starts its embedded file server on a random local port. The prompt `<name>` accepts `get`, `put`, `delete`, or `exit`.

Command Validation
Before sending to the server, commands must match strict regex patterns such as `get("Name");` and `put("Name", a.b.c.d, 12345);`. For `put`/`delete`, the client additionally validates IPv4 octets and the port range. Only matching commands are transmitted.

Request/Response Patterns
- GET: client sends `get("Name");`. Server replies with an acknowledgment, a `found` flag, and (if found) a peer `"ip:port"`. The client then contacts that peer’s file server to fetch the lyrics and saves them locally.
- PUT: client sends `put("Name", ip, port);`. Server replies with an acknowledgment, an `alreadyPresent` flag, and (if not already present) a `success` flag. On success, the client ensures the lyrics file exists locally so it can serve peers.
- DELETE: client sends `delete("Name", ip, port);`. Server replies with an acknowledgment, a `present` flag, and (if present) a `success` flag. On success, the client removes the local lyrics file.

Shutdown
Typing `exit` causes the client to notify the server and close its streams and sockets. The server then closes the connection on its side.

 


## File Server Internals

Each client runs an embedded file server that serves lyrics content by song name to peers.

Lifecycle and Binding
The file server binds a `ServerSocket` on `InetAddress.getLocalHost()` at a random available port. It prints its address/port for use in `put` and `delete`. An accept loop spawns a new handler per inbound connection.

Storage Layout
Lyrics are stored as text files under `/tmp/xdgcache-<user>/<ClientName>/SongName.txt`. The client ensures the base and per‑client directories exist at startup. For simplicity, the current implementation writes the song name itself as the file content.

Permissions
Directories are set world‑readable/writable/executable (conceptually 777) and files are set world‑readable/writable (conceptually 666) using Java’s permission helpers. On non‑POSIX systems these are best‑effort.

Serving Requests
On connection, the handler reads a song name and replies with the lyrics content or a friendly error string. Streams and sockets are closed on completion or error.

Peer Download Flow
After the server returns a peer `ip:port` for `get`, the requesting client opens a TCP connection to the peer’s file server, sends the song name, receives the lyrics as a single UTF string, and saves it locally so it can subsequently serve others.

 
