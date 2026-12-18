# Tic-Tac-Toe Online - Protocol

## Format

- TCP, default port 5555, UTF-8 text.
- One message per line (ends with `\n`). Maximum line length 2048 characters.
- A line is `COMMAND|arg1|arg2|...`. The command name uses only `A-Z` and `_`.
- Escaping inside arguments, so chat text can contain any character:

| Character in text | Sent as |
|---|---|
| `\` | `\\` |
| `\|` | `\p` |
| line feed | `\n` |
| carriage return | `\r` |

  Example: the chat text `a|b` is sent as `CHAT|a\pb`.
- The server checks every move. The client never decides if a move is legal.
- Heartbeat: the server sends `PING` every 5 s; the client answers `PONG`. A client that sends
  nothing for 15 s is disconnected. The client treats 15 s without any data from the server as
  "server not responding".
- Wrong lines get `ERROR|reason` and the connection stays open. After 20 bad lines in a row, or one
  line over 2048 characters, the server sends `BYE` and closes the connection.

Board cells are numbered 0 to 8, row by row. A board is sent as 9 characters (`X`, `O` or `.`),
for example `X...O....`.

## Client to server

| Command | Arguments | Meaning | Example |
|---|---|---|---|
| REGISTER | username, password | Create an account (username 3-16 letters/digits/_, password 4-64 chars) | `REGISTER\|alice\|pw1234` |
| LOGIN | username, password | Log in. Only allowed once per account at the same time | `LOGIN\|alice\|pw1234` |
| LOGOUT | - | Log out and close the connection | `LOGOUT` |
| CHAT | text | Message in the lobby chat (max 300 chars) | `CHAT\|hello all` |
| INVITE | username | Challenge another player | `INVITE\|bob` |
| ACCEPT | inviter | Accept an invitation | `ACCEPT\|alice` |
| DECLINE | inviter | Decline an invitation | `DECLINE\|alice` |
| MOVE | cell 0-8 | Place your mark | `MOVE\|4` |
| ROOM_CHAT | text | Message to the opponent in the game room | `ROOM_CHAT\|good game` |
| REMATCH | YES or NO | After a game: play again or not | `REMATCH\|YES` |
| LEAVE_ROOM | - | Leave the room (counts as a loss if the game is running) | `LEAVE_ROOM` |
| GET_LEADERBOARD | - | Ask for the top 20 players | `GET_LEADERBOARD` |
| GET_HISTORY | - | Ask for your last 20 matches | `GET_HISTORY` |
| PONG | - | Answer to PING | `PONG` |
| PING | - | Optional check by the client; server answers PONG | `PING` |

## Server to client

| Command | Arguments | Meaning | Example |
|---|---|---|---|
| HELLO | version | First line after connecting | `HELLO\|1.0` |
| REGISTER_OK | username | Account created | `REGISTER_OK\|alice` |
| REGISTER_FAIL | reason | Name taken or invalid input | `REGISTER_FAIL\|username already taken` |
| LOGIN_OK | username, wins, losses, draws | Login accepted | `LOGIN_OK\|alice\|3\|1\|0` |
| LOGIN_FAIL | reason | Wrong password or already online | `LOGIN_FAIL\|this account is already logged in` |
| USERS | name:STATUS ... | Full online list, sent to everyone on every change. STATUS is LOBBY or PLAYING | `USERS\|alice:LOBBY\|bob:PLAYING` |
| CHAT_MSG | from, text | Lobby chat message | `CHAT_MSG\|bob\|hi` |
| INFO | text | Information (player joined or left) | `INFO\|bob left` |
| INVITE_SENT | target | Invitation delivered | `INVITE_SENT\|bob` |
| INVITED | inviter | Someone challenges you | `INVITED\|alice` |
| INVITE_DECLINED | target | The other player declined | `INVITE_DECLINED\|bob` |
| INVITE_FAIL | reason | Invitation not possible or no longer valid | `INVITE_FAIL\|bob is already playing` |
| GAME_START | roomId, opponent, yourMark | A game starts. X moves first | `GAME_START\|7\|bob\|X` |
| BOARD | cells, turn | Board after every move; turn is X, O or `-` when the game is over | `BOARD\|X...O....\|X` |
| MOVE_FAIL | reason | Move refused (not your turn, cell taken, out of range, game over) | `MOVE_FAIL\|not your turn` |
| GAME_OVER | WIN/LOSE/DRAW, reason, line | End of game. Reason: LINE, FULL, FORFEIT (opponent disconnected), LEFT (a player left). Line: winning cells or `-` | `GAME_OVER\|WIN\|LINE\|0,4,8` |
| ROOM_CHAT_MSG | from, text | Room chat message | `ROOM_CHAT_MSG\|bob\|nice` |
| REMATCH_REQ | from | Opponent wants a rematch | `REMATCH_REQ\|bob` |
| ROOM_CLOSED | reason | Room closed, both players are back in the lobby | `ROOM_CLOSED\|bob disconnected` |
| LEADERBOARD | name:w:l:d ... | Top 20, sorted by points (win 3, draw 1) | `LEADERBOARD\|alice:5:1:2\|bob:2:4:2` |
| HISTORY | when;opponent;result;reason ... | Last 20 matches, newest first | `HISTORY\|2026-12-18 15:20:01;bob;WIN;LINE` |
| ERROR | reason | The last line was not accepted | `ERROR\|unknown command FOO` |
| BYE | reason | The server closes the connection | `BYE\|server shutting down` |
| PING | - | Heartbeat, answer with PONG | `PING` |
| PONG | - | Answer to a client PING | `PONG` |

## Diagrams

Sequence diagrams and flowcharts are in `docs/diagrams/`:

- `seq_login.png` - connect, register, login
- `seq_lobby_chat.png` - lobby, online list, chat, heartbeat
- `seq_invite.png` - invite, accept, decline
- `seq_game.png` - one game until win or draw, then rematch
- `seq_client_down.png` - client crashes during a game
- `seq_server_down.png` - server down and reconnect
- `flow_session.png` - flowchart of one client session
- `flow_server_handler.png` - flowchart of the server reader thread
