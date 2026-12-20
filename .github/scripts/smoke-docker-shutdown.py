from base64 import b64encode
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import subprocess
from threading import Event, Lock, Thread
from time import monotonic, sleep
from urllib.parse import urlsplit
from urllib.request import Request, urlopen

COMPOSE = ["docker", "compose", "-p", "pantrio-smoke", "-f", "docker/compose.yaml",
           "-f", "docker/compose.ci.yaml"]
BASE_URL = "http://127.0.0.1:8081"
STUB_PORT = 18089
BARCODE = "737628064502"
ENRICHED_NAME = "Shutdown smoke product"


def command(args, *, script=None, timeout=15):
    result = subprocess.run(args, input=script, capture_output=True, text=True, timeout=timeout, check=False)
    if result.returncode:
        raise RuntimeError(f"{args[0]} command failed ({result.returncode}):\n{result.stdout}\n{result.stderr}")
    return result.stdout.strip()


def post(path, body=None):
    credential = b64encode(f"user:{os.environ['PANTRIO_USER_PASSWORD']}".encode()).decode()
    request = Request(
        BASE_URL + path, method="POST",
        headers={"Authorization": f"Basic {credential}", "Content-Type": "application/json"},
        data=None if body is None else json.dumps(body).encode(),
    )
    with urlopen(request, timeout=10) as response:
        return response.status, response.read()


def await_shutdown_start(container):
    deadline = monotonic() + 10
    while monotonic() < deadline:
        running = command(["docker", "inspect", "--format", "{{.State.Running}}", container])
        if running != "true":
            raise RuntimeError("Pantrio exited before the in-flight product lookup was released")
        logs = command(["docker", "logs", "--tail", "150", container])
        if "Commencing graceful shutdown" in logs:
            return
        sleep(0.25)
    raise RuntimeError("Pantrio did not report graceful shutdown after SIGTERM")


def verify_oracle(item_id):
    connect = f"{os.environ['APP_USER']}/{os.environ['APP_USER_PASSWORD']}@localhost:1521/XEPDB1"
    result = command(
        [*COMPOSE, "exec", "-T", "oracle-db", "sqlplus", "-S", "-L", connect],
        script=f"""WHENEVER SQLERROR EXIT SQL.SQLCODE
WHENEVER OSERROR EXIT FAILURE
SET HEADING OFF
SET FEEDBACK OFF
SET PAGESIZE 0
SET VERIFY OFF
SET ECHO OFF
SELECT 'ITEM_PERSISTED:' || COUNT(*) FROM items
 WHERE id = {item_id} AND name = '{ENRICHED_NAME}' AND enriched_at IS NOT NULL;
SELECT 'BATCH_TERMINAL:' || status || ':' || exit_code FROM batch_job_execution;
EXIT
""",
    )
    markers = [line.strip() for line in result.splitlines()]
    terminal_rows = [line for line in markers if line.startswith("BATCH_TERMINAL:")]
    if markers.count("ITEM_PERSISTED:1") != 1 or terminal_rows != ["BATCH_TERMINAL:COMPLETED:COMPLETED"]:
        raise RuntimeError(f"SIGTERM did not leave enrichment and batch completion committed:\n{result}")


def verify_batch_events(container):
    events = [json.loads(line) for line in command(["docker", "logs", container]).splitlines()
              if line.startswith("{") and line.endswith("}")]
    submissions = [event for event in events
                   if event.get("event", {}).get("action") == "batch.enrichment.submitted"]
    summaries = [event for event in events
                 if event.get("event", {}).get("action") == "batch.enrichment.step"]
    if len(submissions) != 1 or len(summaries) != 1:
        raise RuntimeError("Expected one structured job submission and one step summary")
    summary = summaries[0]
    execution = submissions[0].get("job_execution_id")
    if type(execution) is not int or summary.get("job_execution_id") != execution:
        raise RuntimeError("Submission and step summary do not identify the same execution")
    if summary.get("batch") != {
        "status": "COMPLETED", "read_count": 1, "write_count": 1, "filter_count": 0, "skip_count": 0,
    }:
        raise RuntimeError("Structured step counts did not match persisted enrichment")


def smoke():
    lookup_started, release_lookup, duplicate_lookup = Event(), Event(), Event()
    lookup_lock = Lock()

    class OpenFoodFactsStub(BaseHTTPRequestHandler):
        def do_GET(self):
            if urlsplit(self.path).path != f"/api/v2/product/{BARCODE}":
                self.send_error(404)
                return
            with lookup_lock:
                already_started = lookup_started.is_set()
                lookup_started.set()
            if already_started:
                duplicate_lookup.set()
                self.send_error(409)
                return
            if not release_lookup.wait(timeout=35):
                self.send_error(504)
                return
            response = json.dumps({
                "code": BARCODE,
                "status": 1,
                "product": {"code": BARCODE, "product_name": ENRICHED_NAME},
            }).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(response)))
            self.end_headers()
            self.wfile.write(response)

    with ThreadingHTTPServer(("0.0.0.0", STUB_PORT), OpenFoodFactsStub) as stub:
        thread = Thread(target=stub.serve_forever, daemon=True)
        thread.start()
        try:
            status, body = post("/api/v1/items", {"name": "Before shutdown", "barcode": BARCODE})
            item_id = json.loads(body)["id"]
            if status != 201 or type(item_id) is not int:
                raise RuntimeError("Expected HTTP 201 and a numeric ID when creating the smoke-test item")
            status, _ = post("/api/v1/pull/job")
            if status != 202 or not lookup_started.wait(timeout=15):
                raise RuntimeError("Enrichment was not running against the local stub")
            # Hold longer than the ordinary 5s OpenFoodFacts timeout; this run uses the CI 45s timeout.
            if duplicate_lookup.wait(timeout=8):
                raise RuntimeError("The product lookup retried before the held fixture was released")
            container = command([*COMPOSE, "ps", "-q", "app"])
            if not container:
                raise RuntimeError("Could not identify the Pantrio app container")
            command(["docker", "kill", "--signal", "TERM", container])
            await_shutdown_start(container)
            release_lookup.set()
            process_status = command(["docker", "wait", container], timeout=60)
            if process_status not in {"0", "143"}:
                raise RuntimeError(f"Unexpected Pantrio process status after SIGTERM: {process_status}")
            if duplicate_lookup.is_set():
                raise RuntimeError("The held product lookup was unexpectedly retried")
            verify_oracle(item_id)
            verify_batch_events(container)
            print("SIGTERM drained the in-flight enrichment and committed the item and completed job.")
        finally:
            release_lookup.set()
            stub.shutdown()
            thread.join(timeout=5)


if __name__ == "__main__":
    smoke()
