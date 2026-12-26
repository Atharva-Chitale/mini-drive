# Mini Drive

A small Google Drive that uploads only the parts of a file that changed.

**Try it:** https://mini-drive-09b9.onrender.com (click "Try demo", no account needed. The first page can take about a minute.)

Add one line to the top of a 25 MB CSV file and upload it again: Mini Drive sends about 0.1 MB, not 25 MB. Older versions stay and can be downloaded or restored.

![Upload page: a 10 MB file where only one piece was sent](docs/upload.png)

## How it works

1. The browser cuts the file into pieces of 64 KB to 1 MB. The cuts depend on the content, so a change moves only the cuts near it.
2. Each piece gets a SHA-256 hash. The server answers which pieces this user has not uploaded yet.
3. Only those are sent. The server hashes each one again before it accepts it.
4. A version is an ordered list of pieces, saved in one database transaction.

```
Browser  ->  Spring Boot  ->  PostgreSQL (users, files, versions, lists of pieces)
                          ->  S3-compatible storage (the bytes)
```

You can also put files in folders, bring back old versions and deleted files, and share a file by email so another person can view or edit it.

## Measured results

A 25 MB CSV file, cut into 75 pieces, in Edge on a laptop with local storage:

| Change | Sent |
|---|---|
| First upload | 25 MB |
| One line added at the top | 0.1 MB (1 piece) |
| One line in the middle made longer | 0.4 MB (1 piece) |
| Same file again | 0 |
| Connection lost after 40 pieces, then tried again | only the other 35 pieces |

## Design choices

- **Content-defined chunking.** With fixed 256 KB pieces, one new line at the top would change every piece. A rolling hash over the last 32 bytes picks the cuts instead.
- **A hash is not a password.** Each piece is stored once for all users, but the server only tells you about pieces *you* uploaded. So nobody can get a file by knowing its hashes.
- **Two people saving at once.** The file row is locked and every save names the version it started from. In a test with 10 saves at the same time, 1 works and 9 get a conflict error.
- **Sharing keeps the savings.** An editor never uploaded the owner's pieces. So for a shared file, the check also counts pieces already in that file, but only for people who may edit it. In a test, an editor added one line to a 10 MB file and sent 194 KB.
- **Safe cleanup.** Files can share pieces, so deleting a file never deletes pieces. An hourly job removes pieces that no version has used for 24 hours.
- **Low memory.** Uploads and downloads handle one piece at a time and never the whole file.

## Limits

- 25 MB per file and 50 MB per user, because it runs on free services.
- It helps little with ZIP, DOCX or edited photos. They are compressed, so a small edit changes most of the bytes.
- The free server sleeps when nobody visits. The first page can take about a minute.
- No live editing, desktop app, virus scan or email check.

## Built with

Java 21, Spring Boot, Spring Security, PostgreSQL, Flyway, and plain HTML, CSS and JavaScript.

## Run it on your computer

You need Java 21 and Docker.

```
docker run -d --name minidrive-db -e POSTGRES_USER=minidrive -e POSTGRES_PASSWORD=choose-one -e POSTGRES_DB=minidrive -p 127.0.0.1:5434:5432 postgres:17
```

Set these environment variables:

| Name | Value |
|---|---|
| `MINIDRIVE_DB_URL` | `jdbc:postgresql://localhost:5434/minidrive` |
| `MINIDRIVE_DB_USER` | `minidrive` |
| `MINIDRIVE_DB_PASSWORD` | the password you chose |

Then run `./mvnw spring-boot:run` (on Windows `.\mvnw spring-boot:run`) and open http://localhost:8080. Pieces are saved in the `data` folder.

Tests:

```
./mvnw test
node --test "src/test/js/*.test.mjs"
```
