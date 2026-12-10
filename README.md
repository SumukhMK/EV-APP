# EV-APP

## Run the whole stack locally

Needs Docker Desktop. One command builds and starts Postgres, the API and the
web app, then waits until all three are healthy:

| | Start | Stop | Logs |
|---|---|---|---|
| macOS | `./start-mac.sh` | `./start-mac.sh stop` | `./start-mac.sh logs` |
| Windows | `start-windows.bat` | `start-windows.bat stop` | `start-windows.bat logs` |

Then open http://localhost:5173 and sign in as `priya@g1mobility.in` /
`demo-build` (the local seed account). The first build takes a few minutes;
later starts reuse it. Stopping keeps the database's data.

The scripts run `docker compose --profile full up -d --build --wait` in
`backend/`. For day-to-day frontend or backend work with hot reload, run the
pieces directly instead: see `backend/README.md` and `frontend/app/.env.example`.
