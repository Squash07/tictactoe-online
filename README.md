# Tic-Tac-Toe Online with Lobby and Chat

Final project for EF234302 Object-Oriented Programming (C), 2025/2026.
A client-server application with a Swing GUI and Java sockets: players register, meet in a lobby,
chat, challenge each other and play Tic-Tac-Toe. Results are stored in a SQLite database.

Team:

- Fawwas Razzan Sulfi Andreyawan (5025251202) - server, database, server side of the protocol
- Shine Lee Romenzio Tarigan (5025251058) - client, GUI, client side of the protocol
- Both - testing and documentation

## Features

- Register and login (PBKDF2 password hash with salt). One account cannot be logged in twice.
- Lobby with a live list of online players (and who is playing) and a general chat.
- Challenge a player, accept or decline.
- 3x3 Tic-Tac-Toe. Turns and moves are checked on the server. Win, draw and rematch (marks swap).
- Chat inside the game room.
- Leaderboard (win 3 points, draw 1 point) and match history, stored in SQLite.
- Logout.
- Server down: the client shows "Connection lost" with the reason and has a Reconnect button.
- Client down: the server notices a closed socket at once and a frozen client by heartbeat
  (PING every 5 s, timeout 15 s). The opponent wins by forfeit and the player is removed from the list.
- All connection errors are handled and written to `server.log`.

## Requirements

- JDK 17 or newer (tested with 17 target on JDK 21)
- Maven 3.8 or newer (only for building)

`server.jar` contains the SQLite driver for Windows, Linux and macOS on 64-bit x86 and ARM
(other platforms are left out to keep the file small).

## Quick start (ready-made jars)

The submission ZIP has the jars in `bin/`. In that folder:

```
java -jar server.jar        # keep this window open
java -jar client.jar        # first player
java -jar client.jar        # second player
```

Register two accounts (for example `alice` and `bob`, password `pw1234`) and log in with both.

## Build

```
mvn package
```

This runs all tests and creates `target/server.jar` and `target/client.jar`.
To build without tests: `mvn package -DskipTests`.

## Run

Server (default port 5555, database file `tictactoe.db` in the current folder):

```
java -jar target/server.jar [port] [database-file]
```

Client (default `localhost 5555`; host and port can also be changed on the login screen):

```
java -jar target/client.jar [host] [port]
```

### Two laptops in one network

1. On laptop A start the server: `java -jar server.jar`.
2. Find the IP of laptop A (`ipconfig` on Windows, `ip a` on Linux, `ifconfig` on macOS), e.g. `192.168.1.10`.
3. Allow TCP port 5555 in the firewall of laptop A.
4. On laptop B start the client: `java -jar client.jar 192.168.1.10 5555`.

## How to play

1. Enter server, port, username and password. Press Register the first time, then Login.
2. In the lobby, select a player in the list and press Challenge. The other player sees an
   invitation and presses Accept or Decline.
3. In the game, click a cell when the status says "Your turn". X always starts.
4. After the game press Rematch to play again (the other player must agree) or Leave room.
5. Leaderboard and My history are in the top right of the lobby. Logout closes the session.

Screenshots are in `docs/screenshots/`.

### Checking every feature

A full step-by-step script (25 steps: register, login, double login, chat, decline, accept, turn
check, room chat, win, rematch, draw, leave, leaderboard, history, client down, server down,
reconnect, logout, port in use, log) with the expected result of each step is in the report,
section 7.2. The short version:

1. Register and log in as `alice` (window A) and `bob` (window B); each sees the other in the list.
2. Chat in the lobby, then challenge bob from alice; bob declines once, then accepts.
3. Play until someone wins, ask for a rematch, play a draw, leave the room.
4. Open Leaderboard and My history.
5. Start a game and close window B: window A wins by forfeit and bob leaves the list.
6. Stop the server with Ctrl+C: the client shows "Connection lost"; start the server again and press Reconnect.

## Tests

```
mvn test
```

80 JUnit 5 tests, all passing:

| Group | Class | Tests |
|---|---|---|
| Unit: protocol parser | `MessageTest` | 7 |
| Unit: game rules | `BoardTest` | 17 |
| Unit: password hashing | `PasswordHasherTest` | 3 |
| Unit: database (DAO) | `DaoTest` | 9 |
| Server tested with stub client (designed by Shine) | `ServerProtocolTest` | 13 |
| Client down / exception handling with stub clients | `ServerFaultTest` | 9 |
| Client tested with stub server (designed by Fawwas) | `ClientWithStubServerTest` | 14 |
| Multithreaded | `MultiClientStressTest` | 3 |
| Performance | `PerformanceTest` | 5 |

Distributed test (server and clients in separate JVM processes over TCP, incl. `kill -9` of a
client and stopping the server):

```
mvn package -DskipTests
scripts/distributed-test.sh            # everything on localhost
scripts/distributed-test.sh 192.168.1.10 5555   # clients against a server on another laptop
```

Results: `docs/test-results/`.

## Performance (measured, 4-core cloud VM, localhost)

| Criterion | Target | Measured |
|---|---|---|
| Move round trip, 1 game | < 50 ms | 0.11 ms average, 0.25 ms p95 |
| Move round trip, 100 clients playing at once | < 50 ms average | 8.9 ms average |
| Clients online at once | >= 100 | 200 stable, chat to all 200 in 138 ms |
| Crashed client removed | < 1 s | under 1 ms |
| Frozen client removed (heartbeat) | <= 20 s | 20.0 s |
| Client notices server stop | < 1 s | about 5 ms |

## Troubleshooting

| Problem | Solution |
|---|---|
| `Port 5555 is already in use` | Another server is running. Stop it or start with another port: `java -jar server.jar 6000`, then use port 6000 in the client. |
| `Cannot connect to host:port. Is the server running?` | Start the server first, check host and port. |
| Client on another laptop cannot connect | Use the IP of the server laptop, not `localhost`. Both laptops must be in the same network. Allow port 5555 in the firewall (Windows Defender Firewall: inbound rule for TCP 5555 or allow Java). |
| `Connection lost` dialog | The server was stopped or the network is down. Start the server again and press Reconnect. |
| `UnsupportedClassVersionError` | Java is too old. Install JDK 17 or newer and check `java -version`. |
| `this account is already logged in` | The account is open in another window. Log out there, or wait up to 20 s if that client crashed. |
| `Cannot open database` / `database is locked` | Only one server may use the same `.db` file. Stop the other server or pass another file: `java -jar server.jar 5555 other.db`. Check write permission of the folder. |
| No window appears (Linux server without display) | The client needs a desktop. Run the server only on headless machines. |
| Server errors | Read `server.log` in the folder where the server was started. |

## Project structure

```
src/main/java/tictactoe/common   protocol (Message, Protocol), Board, LineConnection
src/main/java/tictactoe/server   GameServer, ClientHandler, Lobby, GameRoom, Database, DAOs
src/main/java/tictactoe/client   ServerConnection, ClientSession, Swing GUI, BotClient
src/test/java/...                JUnit tests, StubClient, StubServer, GUI screenshot tour
docs/PROTOCOL.md                 all protocol messages
docs/diagrams/                   class, database, sequence and flow diagrams (PlantUML + PNG)
docs/screenshots/                GUI screenshots
docs/test-results/               performance and distributed test output
scripts/distributed-test.sh      multi-process test
```
