"""Disposable Level A HTTP/STOMP demo. No React, live ML or external services."""

import base64
from contextlib import contextmanager
from decimal import Decimal
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import queue
import re
import secrets
import socket
import subprocess
import sys
import threading
import time
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from uuid import UUID, uuid4
import xml.etree.ElementTree as ET

import be43_postgres as pg

DB = "ai_chatbot_be44_it"
MIGRATOR = DB + "_migrator"
APP = DB + "_app"
FIXTURE = DB + "_fixture"
MODEL = "be44-deterministic-stub"
ORIGIN = "http://127.0.0.1:5173"
TARGET = pg.BACKEND / "target/be44-final"
ACK = "/api/v1/conversations"
STAFF = "/api/v1/staff"
CATALOG = "/api/v1/products"
PRODUCTS = "/api/v1/admin/products"
FAQS = "/api/v1/admin/faqs"

# The exact BE-44 Gate 1 grants. No BE-43 identities or targets are used.
ACL = {
    APP: {**pg.CHAT[pg.APP],
          "products": pg.ADMIN[pg.APP]["products"],
          "faqs": pg.ADMIN[pg.APP]["faqs"]},
    FIXTURE: {
        "customer_sessions": ("id created_at expires_at", "public_token_hash created_at expires_at", ""),
        "staff_users": ("id role created_at", "email password_hash role", ""),
        "model_versions": ("id version", "version", ""),
        "conversations": (pg.CONV, "", ""),
        "messages": (pg.MSG.replace(" request_payload_hash", ""), "", ""),
        "handoff_events": (pg.AUDIT, "", ""),
        "intent_predictions": (pg.PRED, "", ""),
        "products": (f"id {pg.PRODUCT} created_at updated_at", f"id {pg.PRODUCT}", ""),
        "faqs": (f"id {pg.FAQ} updated_at", f"id {pg.FAQ}", ""),
    },
}

GREETING = "Xin chào!"
PRODUCT_ASK = "Giá RT-DT-001 là bao nhiêu?"
MISSING = "Giá bao nhiêu?"
HUMAN = "Cho tôi gặp nhân viên."
UNAVAILABLE = "Tôi muốn xem thêm thông tin."
ADMIN_SKU = "RT-PK-990"
ADMIN_PRODUCT_ASK = f"Giá {ADMIN_SKU} là bao nhiêu?"
ADMIN_FAQ_ASK = "Giao hàng trong bao lâu?"
STATIC_GREETING = "Xin chào! Tôi là trợ lý tư vấn sản phẩm và hỗ trợ khách hàng. Tôi có thể giúp gì cho bạn?"
CLARIFICATION = "Bạn có thể cung cấp thêm thông tin về sản phẩm cần tư vấn không?"

JAVA_TOOLS = """
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import io.github.ltacode.aichatbot.AiChatbotApplication;
import org.springframework.boot.SpringApplication;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

class Be44Tools {
    public static void main(String[] args) throws Exception {
        try (var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            if ("hash".equals(args[0])) {
                var encoder = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
                for (String password; (password = input.readLine()) != null;) {
                    System.out.println(encoder.encode(password));
                }
                return;
            }
            if ("backend".equals(args[0])) {
                try (var context = SpringApplication.run(AiChatbotApplication.class, Arrays.copyOfRange(args, 1, args.length))) {
                    input.readLine();
                }
                return;
            }
            try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()) {
                var ws = client.newWebSocketBuilder().header("Origin", args[2]).subprotocols("v12.stomp")
                        .connectTimeout(Duration.ofSeconds(4))
                        .buildAsync(URI.create(args[1]), new Frames()).get(6, TimeUnit.SECONDS);
                System.out.println("OPEN " + ws.getSubprotocol());
                try {
                    for (String line; (line = input.readLine()) != null;) {
                        String frame = new String(Base64.getDecoder().decode(line), StandardCharsets.UTF_8);
                        ws.sendText(frame, true).get(4, TimeUnit.SECONDS);
                    }
                } finally {
                    ws.abort();
                }
            }
        }
    }

    private static final class Frames implements WebSocket.Listener {
        private final StringBuilder fragments = new StringBuilder();

        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            fragments.append(data);
            if (last) {
                System.out.println("FRAME " + Base64.getEncoder().encodeToString(
                        fragments.toString().getBytes(StandardCharsets.UTF_8)));
                fragments.setLength(0);
            }
            socket.request(1);
            return CompletableFuture.completedFuture(null);
        }

        public CompletionStage<?> onClose(WebSocket socket, int status, String reason) {
            System.out.println("CLOSED " + status);
            return CompletableFuture.completedFuture(null);
        }

        public void onError(WebSocket socket, Throwable failure) {
            System.out.println("ERROR " + failure.getClass().getSimpleName());
        }
    }
}
"""


def require(condition, message):
    pg.demand(condition, message)


def log(message):
    pg.emit(message)


def sql_uuid(value):
    return pg.quote(str(UUID(value)))


def checked_json(value):
    if isinstance(value, dict):
        return {key: ("[REDACTED]" if key.lower() in
                      {"accesstoken", "sessiontoken", "authorization", "password", "publictokenhash", "passwordhash"}
                      else checked_json(item)) for key, item in value.items()}
    if isinstance(value, list):
        return [checked_json(item) for item in value]
    return value


def wait_until(probe, description, seconds=12):
    expires = time.monotonic() + seconds
    while time.monotonic() < expires:
        result = probe()
        if result:
            return result
        time.sleep(0.08)
    raise RuntimeError(f"Timed out: {description}")


@contextmanager
def test_ml(demo):
    decisions = {
        GREETING: ("GREETING", None),
        PRODUCT_ASK: ("PRODUCT_INFO", "RT-DT-001"),
        MISSING: ("PRODUCT_INFO", None),
        ADMIN_PRODUCT_ASK: ("PRODUCT_INFO", ADMIN_SKU),
        ADMIN_FAQ_ASK: ("SHIPPING_INFO", None),
    }

    class Stub(BaseHTTPRequestHandler):
        def log_message(self, *_):
            return

        def do_POST(self):
            if self.path != "/v1/analyze" or self.headers.get_content_type() != "application/json":
                self.send_error(400)
                return
            payload = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            if not isinstance(payload, dict) or set(payload) != {"text"} or not isinstance(payload["text"], str):
                self.send_error(400)
                return
            text = payload["text"]
            with demo.ml_lock:
                demo.ml_calls[text] = demo.ml_calls.get(text, 0) + 1
            status = 503 if text == UNAVAILABLE else 200 if text in decisions else 422
            response = {"error": "synthetic-service-unavailable"} if status == 503 else {"error": "unplanned-input"}
            if status == 200:
                intent, product = decisions[text]
                response = {"intent": intent, "confidence": 0.95, "modelVersion": MODEL,
                            "entities": [{"type": "PRODUCT", "text": product}] if product else []}
            demo.event("ml", {"scenario": demo.scenario, "path": self.path,
                              "status": status, "intent": response.get("intent"), "payloadKeys": ["text"]})
            body = json.dumps(response).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    with ThreadingHTTPServer(("127.0.0.1", 0), Stub) as server:
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        origin = f"http://127.0.0.1:{server.server_address[1]}"
        log(f"ML STUB STARTED | {origin} | deterministic JSON and per-scenario 503")
        try:
            yield origin
        finally:
            server.shutdown()
            thread.join(5)
            require(not thread.is_alive(), "ML stub did not shut down")
            log("ML STUB STOPPED | owned loopback listener closed")


class Stomp:
    def __init__(self, demo, auth):
        self.demo = demo
        self.events = queue.Queue()
        self.pending = []
        self.command = [*demo.java_tools, "stomp", f"ws://127.0.0.1:{demo.port}/ws/chat", ORIGIN]
        self.process = subprocess.Popen(self.command, env=demo.db.env, stdin=subprocess.PIPE,
                                        stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                                        text=True, encoding="utf-8")
        self.reader = threading.Thread(target=self.read, daemon=True)
        self.reader.start()
        try:
            require(self.events.get(timeout=14) == "OPEN v12.stomp", "WebSocket subprotocol not negotiated")
            self.send(f"CONNECT\naccept-version:1.2\nhost:127.0.0.1\nheart-beat:0,0\nAuthorization:{auth}\n\n")
            self.next_frame("CONNECTED")
        except BaseException:
            self.close()
            raise

    def read(self):
        for line in self.process.stdout:
            self.events.put(line.rstrip("\r\n"))
        self.events.put("EOF")

    def send(self, frame):
        wire = base64.b64encode((frame + "\0").encode()).decode("ascii")
        self.process.stdin.write(wire + "\n")
        self.process.stdin.flush()

    def subscribe(self, conversation):
        self.send(f"SUBSCRIBE\nid:chat\ndestination:/user/queue/conversations/{conversation}/messages\nack:auto\n\n")

    def next_frame(self, command, seconds=6, message_id=None):
        expires = time.monotonic() + seconds
        while time.monotonic() < expires:
            try:
                raw = self.pending.pop(0) if self.pending else self.events.get(timeout=max(0, expires - time.monotonic()))
            except queue.Empty:
                break
            require(raw.startswith("FRAME "), f"WebSocket ended before {command}: {raw.split()[0]}")
            chunk = base64.b64decode(raw[6:]).decode()
            packets = [frame.lstrip("\n") for frame in chunk.split("\0") if frame.strip()]
            if not packets:
                continue
            self.pending[:0] = ["FRAME " + base64.b64encode(item.encode()).decode() for item in packets[1:]]
            head, _, body = packets[0].partition("\n\n")
            kind = head.splitlines()[0]
            data = json.loads(body) if kind == "MESSAGE" else None
            self.demo.event("stomp", {"scenario": self.demo.scenario, "command": kind,
                                      "headers": [part.split(":", 1)[0] for part in head.splitlines()[1:]],
                                      "body": data})
            require(kind != "ERROR" or command == "ERROR", "Unexpected STOMP ERROR")
            if kind == command and (message_id is None or data.get("messageId") == message_id):
                return data
        raise TimeoutError(f"No STOMP {command} matched within the deadline")

    def close(self):
        if not self.process.stdin.closed:
            self.process.stdin.close()
        try:
            self.process.wait(6)
        except subprocess.TimeoutExpired:
            self.process.kill()
            self.process.wait(5)
        self.reader.join(timeout=2)
        self.process.stdout.close()
        log(f"WS CLIENT STOPPED | owned PID {self.process.pid}")

    def __enter__(self):
        return self

    def __exit__(self, *_):
        self.close()


class Demo:
    def __init__(self, db, evidence):
        self.db = db
        self.evidence = evidence
        self.scenario = "SETUP"
        self.port = None
        self.status = {}
        self.ml_calls = {}
        self.ml_lock = threading.Lock()
        self.evidence_lock = threading.Lock()
        self.accounts = {}
        self.staff_flow = None

    def event(self, kind, content):
        with self.evidence_lock, (self.evidence / f"{kind}.jsonl").open("a", encoding="utf-8") as stream:
            stream.write(pg.scrub(json.dumps(checked_json(content), ensure_ascii=False), self.db.sensitive) + "\n")

    def fixture(self, sql, record=None):
        value = self.db.sql(DB, FIXTURE, sql)
        if record:
            self.event("sql", {"scenario": self.scenario, "check": record,
                               "statement": " ".join(sql.split()), "result": value})
        return value

    def seed(self):
        self.db.identity(DB, FIXTURE)
        payload = r"""
            BEGIN;
            DO $target$ BEGIN
                IF current_database()<>'ai_chatbot_be44_it' OR current_user<>'ai_chatbot_be44_it_fixture'
                   OR session_user<>current_user OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet
                   OR inet_server_port()<>5432 OR current_schema()<>'public' THEN
                    RAISE EXCEPTION 'BE44 seed target mismatch';
                END IF;
            END $target$;
            \i scripts/seed/electronics-retail-v2.1.0.sql
        """
        products = f"jsonb_to_recordset(current_setting('be10.dataset')::jsonb->'products') x({pg.PRODUCT_TYPES})"
        faqs = f"jsonb_to_recordset(current_setting('be10.dataset')::jsonb->'faqs') x({pg.FAQ_TYPES})"
        pc, fc = ", ".join(pg.PRODUCT.split()), ", ".join(pg.FAQ.split())
        self.fixture(payload + f"""
            INSERT INTO public.products(id,{pc}) SELECT coalesce(id,gen_random_uuid()),{pc} FROM {products};
            INSERT INTO public.faqs(id,{fc}) SELECT coalesce(id,gen_random_uuid()),{fc} FROM {faqs};
            COMMIT;
        """)
        counts = self.fixture(payload + f"""
            SELECT current_setting('be10.dataset')::jsonb->>'classification',
                current_setting('be10.dataset')::jsonb->>'source_version',
                (SELECT count(id) FROM public.products),
                (SELECT count(id) FROM public.faqs),
                (SELECT count(id) FROM public.products WHERE stock_qty IS NULL),
                (SELECT count(p.id) FROM {products} JOIN public.products p ON p.sku=x.sku
                     WHERE {" AND ".join(f"p.{col} IS NOT DISTINCT FROM x.{col}" for col in pg.PRODUCT.split())}
                       AND (x.id IS NULL OR x.id=p.id)),
                (SELECT count(f.id) FROM {faqs} JOIN public.faqs f ON f.intent_code=x.intent_code AND f.subtopic=x.subtopic
                     WHERE {" AND ".join(f"f.{col} IS NOT DISTINCT FROM x.{col}" for col in pg.FAQ.split())}
                       AND (x.id IS NULL OR x.id=f.id));
            ROLLBACK;
        """)
        require(counts == "DEMO_DATASET|electronics-retail-v2.1.0|28|36|28|28|36", "Canonical seed or committed rows differ")
        log("SEED PASS | independent connection | 28 products, all stock NULL | 36 FAQs | source keys and payload matched")

    def make_fixtures(self):
        auth = [(role, "be44-" + name + "@example.invalid", secrets.token_urlsafe(20))
                for role, name in (("STAFF", "staff"), ("STAFF", "other-staff"), ("ADMIN", "admin"))]
        passwords = [password for _, _, password in auth]
        self.db.sensitive.extend(passwords)
        encoder = subprocess.run([*self.java_tools, "hash"], input="\n".join(passwords) + "\n",
                                 encoding="utf-8", capture_output=True, env=self.db.env, timeout=35)
        hashes = encoder.stdout.splitlines()
        require(encoder.returncode == 0 and len(hashes) == 3 and all(x.startswith("$argon2id$") for x in hashes),
                "Synthetic Argon2id generation failed")
        self.db.sensitive.extend(hashes)
        for (role, email, password), digest in zip(auth, hashes):
            account = self.fixture("INSERT INTO public.staff_users(email,password_hash,role) "
                                   f"VALUES ({pg.quote(email)}, {pg.quote(digest)}, {pg.quote(role)}) RETURNING id;")
            self.accounts[email.split("@")[0].removeprefix("be44-")] = (email, password, str(UUID(account)))
        model = self.fixture(f"INSERT INTO public.model_versions(version) VALUES ({pg.quote(MODEL)}) RETURNING id;")
        self.model_id = str(UUID(model))
        self.staff_before = self.fixture("SELECT id,role,created_at FROM public.staff_users ORDER BY id;", "staff timestamps before")
        require(len(self.staff_before.splitlines()) == 3, "Unexpected fixture account count")
        self.expired_token = secrets.token_urlsafe(32)
        self.db.sensitive.append(self.expired_token)
        digest = hashlib.sha256(self.expired_token.encode()).hexdigest()
        self.db.sensitive.append(digest)
        str(UUID(self.fixture("INSERT INTO public.customer_sessions(public_token_hash,created_at,expires_at) "
                             f"VALUES ({pg.quote(digest)},now()-interval '3 hours',now()-interval '1 hour') RETURNING id;")))
        log(f"FIXTURES PASS | synthetic STAFF x2, ADMIN x1, expired Guest x1 and registered {MODEL}")

    def prepare_java(self):
        self.db.prepare_flyway()
        source = self.evidence / "Be44Tools.java"
        source.write_text(JAVA_TOOLS, encoding="utf-8")
        classpath = os.pathsep.join((str(self.evidence / "flyway-lib/*"), str(pg.BACKEND / "target/classes")))
        javac = self.db.java.with_name("javac.exe")
        require(self.db.run([str(javac), "-encoding", "UTF-8", "-cp", classpath, "-d", str(self.evidence), str(source)],
                            {}, "java-helper-compile.log", 35) == 0, "JDK client/encoder compile failed")
        self.java_tools = [str(self.db.java), "-cp", os.pathsep.join((str(self.evidence), classpath)), "Be44Tools"]

    @contextmanager
    def backend(self, stub_origin):
        with socket.socket() as probe:
            try:
                probe.bind(("127.0.0.1", 8080))
            except OSError:
                probe.bind(("127.0.0.1", 0))
            self.port = probe.getsockname()[1]
        raw_log = self.evidence / "backend-raw.log"
        args = [*self.java_tools, "backend", "--spring.profiles.active=local", f"--server.port={self.port}"]
        env = self.db.env | {
            "DB_URL": f"jdbc:postgresql://127.0.0.1:5432/{DB}",
            "DB_USERNAME": APP, "DB_PASSWORD": self.db.passwords[APP],
            "CHAT_WS_ALLOWED_ORIGINS": ORIGIN, "AI_PROCESSING_ENABLED": "true",
            "ML_SERVICE_BASE_URL": stub_origin,
        }
        with raw_log.open("wb") as stream:
            process = subprocess.Popen(args, cwd=pg.BACKEND, env=env, stdin=subprocess.PIPE, stdout=stream, stderr=subprocess.STDOUT)
            try:
                def ready():
                    require(process.poll() is None, "Owned Backend exited during startup")
                    return f"Tomcat started on port {self.port}" in raw_log.read_text(encoding="utf-8", errors="replace")
                wait_until(ready, "owned Backend Tomcat startup", 48)
                with urlopen(f"http://127.0.0.1:{self.port}/health", timeout=4) as response:
                    require(response.status == 200 and json.load(response) == {"status": "UP"}, "Backend /health mismatch")
                self.db.identity(DB, APP)
                log(f"BACKEND STARTED | PID {process.pid} | 127.0.0.1:{self.port} | GET /health 200 | isolated AI=true")
                yield
            finally:
                if process.poll() is None:
                    try:
                        process.stdin.close()
                        process.wait(12)
                    except subprocess.TimeoutExpired:
                        process.kill()
                        process.wait(5)
                log(f"BACKEND STOPPED | owned PID {process.pid} | exit {process.returncode}")
                if not process.stdin.closed:
                    process.stdin.close()
        require(process.returncode == 0 and "Shutdown completed" in raw_log.read_text(encoding="utf-8", errors="replace"),
                "Owned Backend did not evidence graceful pool shutdown")
        # This line is reached on normal exit. Main also sanitizes a failed startup log.
        self.sanitize_backend_log()

    def sanitize_backend_log(self):
        raw = self.evidence / "backend-raw.log"
        if raw.is_file():
            cleaned = pg.scrub(raw.read_text(encoding="utf-8", errors="replace"), self.db.sensitive)
            (self.evidence / "backend.log").write_text(cleaned, encoding="utf-8")
            raw.unlink()

    def http(self, method, path, status, body=None, auth=None, code=None):
        request_id = str(uuid4())
        headers = {"Accept": "application/json", "X-Request-ID": request_id}
        if auth:
            headers["Authorization"] = auth
        data = None
        if body is not None:
            data = body if isinstance(body, bytes) else json.dumps(body, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        request = Request(f"http://127.0.0.1:{self.port}{path}", data=data, method=method, headers=headers)
        try:
            response = urlopen(request, timeout=7)
        except HTTPError as error:
            response = error
        with response:
            raw = response.read()
            data = json.loads(raw) if raw else None
            actual_status = response.status
            ids = response.headers.get_all("X-Request-ID")
        if isinstance(data, dict):
            for token in (data.get("sessionToken"), data.get("accessToken")):
                if isinstance(token, str):
                    self.db.sensitive.append(token)
        self.event("http", {"scenario": self.scenario, "method": method, "path": path,
                            "status": actual_status, "requestId": ids, "body": data})
        require(actual_status == status, f"{method} {path}: expected HTTP {status}, got {actual_status}")
        require(ids == [request_id], f"{method} {path}: request ID envelope mismatch")
        if code:
            require(data.get("code") == code and data.get("requestId") == request_id
                    and isinstance(data.get("details"), dict), f"{method} {path}: expected error code {code}")
        return data

    def guest(self):
        value = self.http("POST", "/api/v1/guest-sessions", 201)
        require(value["status"] == "BOT_ACTIVE" and value["sessionToken"], "Guest session contract mismatch")
        return str(UUID(value["conversationId"])), f"Guest {value['sessionToken']}"

    def send(self, guest, content, client_id=None):
        chat, auth = guest
        row = self.http("POST", f"{ACK}/{chat}/messages", 201,
                        {"clientMessageId": client_id or str(uuid4()), "content": content}, auth)
        require(row["senderType"] == "CUSTOMER" and row["content"] == content and
                isinstance(row["sequenceNo"], str) and row["sequenceNo"].isdigit(), "Unexpected durable CUSTOMER ACK")
        head = self.messages(chat, False)
        require(any(item["messageId"] == row["messageId"] and item["content"] == content for item in head),
                "Independent connection could not see acknowledged CUSTOMER")
        return row

    def login(self, account):
        email, password, account_id = self.accounts[account]
        response = self.http("POST", "/api/v1/auth/login", 200, {"email": email, "password": password})
        require(response["staffId"] == account_id and response["accessToken"], "Login identity mismatch")
        return "Bearer " + response["accessToken"]

    def messages(self, chat, record=True):
        return json.loads(self.fixture(f"""
            SELECT coalesce(jsonb_agg(jsonb_build_object(
                'messageId',id,'sequenceNo',sequence_no::text,'senderType',sender_type,
                'staffId',sender_staff_user_id,'repliedToMessageId',replied_to_message_id,'content',content
            ) ORDER BY sequence_no),'[]'::jsonb) FROM public.messages WHERE conversation_id={sql_uuid(chat)};
        """, "committed history" if record else None))

    def state(self, chat, record=True):
        return json.loads(self.fixture(f"""
            SELECT jsonb_build_object('status',status,'assignedStaffId',assigned_staff_id,'lastSeq',last_message_seq)
            FROM public.conversations WHERE id={sql_uuid(chat)};
        """, "committed status and assignee" if record else None))

    def audits(self, chat):
        return json.loads(self.fixture(f"""
            SELECT coalesce(jsonb_agg(jsonb_build_object('event',event_type,'reason',reason,'staffId',staff_user_id)
                 ORDER BY created_at,id),'[]'::jsonb) FROM public.handoff_events WHERE conversation_id={sql_uuid(chat)};
        """, "committed audit"))

    def prediction(self, message_id):
        return json.loads(self.fixture(f"""
            SELECT coalesce(jsonb_agg(jsonb_build_object('intent',intent_code,'decision',decision,
                'model',model_version_id,'confidence',confidence)),'[]'::jsonb)
            FROM public.intent_predictions WHERE message_id={sql_uuid(message_id)};
        """, "committed prediction"))

    def expect_prediction(self, message, intent, decision):
        require(self.prediction(message["messageId"]) == [
            {"intent": intent, "decision": decision, "model": self.model_id, "confidence": 0.95}],
            f"Prediction did not match {intent}/{decision}")

    def bot(self, guest, source):
        def reply():
            rows = self.messages(guest[0], False)
            return next((row for row in rows if row["senderType"] == "BOT"
                         and row["repliedToMessageId"] == source["messageId"]), None)

        answer = wait_until(reply, "a committed BOT reply")
        self.messages(guest[0])
        return answer

    def calls(self, text):
        with self.ml_lock:
            return self.ml_calls.get(text, 0)

    def wait_handoff(self, chat):
        wait_until(lambda: self.state(chat, False)["status"] == "WAITING_AGENT", "WAITING_AGENT commit")
        self.state(chat)

    def history(self, guest, cursor="0", page_size=2):
        chat, auth = guest
        result = []
        for _ in range(20):
            page = self.http("GET", f"{ACK}/{chat}/messages?" + urlencode({"afterSeq": cursor, "pageSize": page_size}),
                             200, auth=auth)
            next_seq = page["nextSeq"]
            require(isinstance(next_seq, str) and next_seq.isdigit(), "History nextSeq lost decimal-string format")
            items = page["messages"]
            require(all(isinstance(x["sequenceNo"], str) and x["sequenceNo"].isdigit()
                        and int(x["sequenceNo"]) > int(cursor) for x in items), "Invalid History cursor page")
            require(next_seq == (items[-1]["sequenceNo"] if items else cursor), "History cursor did not match last merged row")
            result.extend(items)
            cursor = next_seq
            if not page["hasMore"]:
                return result, cursor
        raise RuntimeError("History still has more after bounded loop")

    def a01(self):
        guest = self.guest()
        session = self.fixture(f"""
            SELECT c.status,c.last_message_seq,s.id,round(extract(epoch FROM s.expires_at-s.created_at))
            FROM public.conversations c JOIN public.customer_sessions s ON s.id=c.customer_session_id
            WHERE c.id={sql_uuid(guest[0])};
        """, "committed Guest/session join")
        parts = session.split("|")
        require(len(parts) == 4 and parts[:2] == ["BOT_ACTIVE", "0"] and parts[3] == "7200",
                "Guest/session commit or TTL mismatch")
        require(self.history(guest) == ([], "0"), "New Guest history is not empty")

    def a02(self):
        guest = self.guest()
        ack = self.send(guest, GREETING)
        answer = self.bot(guest, ack)
        self.expect_prediction(ack, "GREETING", "AUTO_REPLY")
        require(answer["content"] == STATIC_GREETING and self.calls(GREETING) == 1, "Greeting was not the approved template")
        rows, cursor = self.history(guest, page_size=1)
        require([r["messageId"] for r in rows] == [ack["messageId"], answer["messageId"]] and cursor == "2",
                "History of greeting was not the committed pair")

    def a03(self):
        sku = self.fixture("SELECT price,stock_qty IS NULL FROM public.products WHERE sku='RT-DT-001';",
                           "canonical product price and unknown stock")
        require(sku == "27990000.00|t", "Unexpected canonical price or stock")
        guest = self.guest()
        ack = self.send(guest, PRODUCT_ASK)
        answer = self.bot(guest, ack)
        self.expect_prediction(ack, "PRODUCT_INFO", "AUTO_REPLY")
        require("27990000 VND" in answer["content"] and "tồn kho" not in answer["content"].lower()
                and self.calls(PRODUCT_ASK) == 1, "BOT answer did not use only the priced fact")

    def a04(self):
        guest = self.guest()
        ack = self.send(guest, MISSING)
        answer = self.bot(guest, ack)
        self.expect_prediction(ack, "PRODUCT_INFO", "CLARIFY")
        require(answer["content"] == CLARIFICATION and self.calls(MISSING) == 1, "Unexpected CLARIFY text")
        require(self.state(guest[0])["status"] == "BOT_ACTIVE", "Clarification changed conversation state")

    def a05(self):
        guest = self.guest()
        ack = self.send(guest, HUMAN)
        self.wait_handoff(guest[0])
        audit = self.audits(guest[0])
        require(audit == [{"event": "REQUESTED", "reason": "PRE_ML_HUMAN_SUPPORT_REQUESTED", "staffId": None}],
                "Explicit human request did not produce one expected audit")
        require(self.calls(HUMAN) == 0 and not self.prediction(ack["messageId"])
                and [x["messageId"] for x in self.messages(guest[0])] == [ack["messageId"]],
                "Explicit human request used ML or created a prediction/BOT")

    def a06(self):
        guest = self.guest()
        ack = self.send(guest, UNAVAILABLE)
        self.wait_handoff(guest[0])
        require(self.calls(UNAVAILABLE) == 2, "Expected original ML HTTP 503 and exactly one retry")
        require(self.audits(guest[0]) == [
            {"event": "REQUESTED", "reason": "ML_HTTP_SERVER_ERROR_503", "staffId": None}],
            "Fallback did not produce one terminal ML audit")
        require(not self.prediction(ack["messageId"]) and
                [m["messageId"] for m in self.messages(guest[0])] == [ack["messageId"]],
                "Fallback did not preserve original CUSTOMER as the sole message")
        rows, _ = self.history(guest)
        require(rows == [ack], "REST History no longer matched the successful ACK")

    def wait_subscription(self, connection, guest):
        # Simple Broker has no SUBSCRIBE receipt. A matched committed notification proves registration.
        for attempt in range(1, 4):
            ack = self.send(guest, f"Synthetic subscription probe {attempt}")
            try:
                self.notification(connection, guest, ack, "CUSTOMER", seconds=2)
                return ack
            except TimeoutError:
                continue
        raise RuntimeError("No committed notification established subscription readiness")

    def notification(self, connection, guest, ack, kind, seconds=6):
        frame = connection.next_frame("MESSAGE", seconds, ack["messageId"])
        require(frame == {"type": "MESSAGE_CREATED", "conversationId": guest[0],
                          "messageId": ack["messageId"], "sequenceNo": ack["sequenceNo"], "senderType": kind},
                "STOMP notification violated the five-field payload")

    def staff_reply(self, guest, staff, text):
        return self.http("POST", f"{STAFF}/conversations/{guest[0]}/messages", 201,
                         {"clientMessageId": str(uuid4()), "content": text}, staff)

    def a07(self):
        guest = self.guest()
        ack = self.send(guest, GREETING)
        self.bot(guest, ack)
        result = self.http("POST", f"{ACK}/{guest[0]}/handoff", 202, {}, guest[1])
        require(result == {"status": "WAITING_AGENT"}, "Manual handoff response changed")
        staff = self.login("staff")
        other_staff = self.login("other-staff")
        queue_before = self.http("GET", f"{STAFF}/queue?page=0&pageSize=50", 200, auth=staff)
        require(any(x["conversationId"] == guest[0] and x["status"] == "WAITING_AGENT"
                    for x in queue_before["conversations"]), "Guest did not enter Staff queue")
        claim = self.http("POST", f"{STAFF}/conversations/{guest[0]}/claim", 200, auth=staff)
        staff_id = self.accounts["staff"][2]
        state = self.state(guest[0])
        require(claim["status"] == state["status"] == "AGENT_ACTIVE"
                and claim["assignedStaffId"] == state["assignedStaffId"] == staff_id, "Claim assignee mismatch")
        queue_after = self.http("GET", f"{STAFF}/queue", 200, auth=staff)
        require(all(x["conversationId"] != guest[0] for x in queue_after["conversations"]), "Claimed item remained in queue")
        require(self.audits(guest[0]) == [
            {"event": "REQUESTED", "reason": "GUEST_REQUEST", "staffId": None},
            {"event": "CLAIMED", "reason": "STAFF_CLAIM", "staffId": staff_id}], "Manual handoff/claim audit mismatch")
        before = self.messages(guest[0], False)
        self.http("POST", f"{STAFF}/conversations/{guest[0]}/messages", 403,
                  {"clientMessageId": str(uuid4()), "content": "Synthetic denied reply"}, other_staff, "FORBIDDEN")
        require(before == self.messages(guest[0], False) and state == self.state(guest[0], False), "Denied Staff changed database")
        with Stomp(self, guest[1]) as ws:
            ws.subscribe(guest[0])
            self.wait_subscription(ws, guest)
            reply = self.staff_reply(guest, staff, "Phản hồi tổng hợp từ nhân viên.")
            self.notification(ws, guest, reply, "STAFF")
            actual = next((m for m in self.messages(guest[0]) if m["messageId"] == reply["messageId"]), None)
            require(actual and actual["staffId"] == staff_id and actual["senderType"] == "STAFF"
                    and actual["content"] == reply["content"], "Committed Staff reply or attribution differed")
        self.staff_flow = guest, staff

    def a08(self):
        guest, staff = self.staff_flow
        with Stomp(self, guest[1]) as before_ws:
            before_ws.subscribe(guest[0])
            self.wait_subscription(before_ws, guest)
            rows, cursor = self.history(guest, page_size=2)
        # The previous transport has closed before either offline write.
        offline = [self.staff_reply(guest, staff, f"Tin tổng hợp khi Guest offline {i}.") for i in (1, 2)]
        with Stomp(self, guest[1]) as after_ws:
            after_ws.subscribe(guest[0])
            live = self.wait_subscription(after_ws, guest)
            recovered, new_cursor = self.history(guest, cursor, page_size=1)
            retried, _ = self.history(guest, cursor, page_size=1)
        require(len(recovered) >= 3 and recovered == retried, "REST recovery did not return a stable set of pages")
        recovered_ids = {m["messageId"] for m in recovered}
        require(all(m["messageId"] in recovered_ids for m in [*offline, live]), "Offline or concurrent live write went missing")
        merged = {m["messageId"]: m for m in [*rows, *recovered, *retried]}
        ordered = sorted(merged.values(), key=lambda row: int(row["sequenceNo"]))
        db_rows = self.messages(guest[0])
        require([(m["messageId"], m["sequenceNo"]) for m in ordered]
                == [(m["messageId"], m["sequenceNo"]) for m in db_rows], "Merged history disagrees with committed order or IDs")
        require(new_cursor == db_rows[-1]["sequenceNo"], "Cursor is not the last merged History sequence")
        self.event("sql", {"scenario": self.scenario, "check": "STOMP reconnect/REST merge",
                           "previousCursor": cursor, "nextCursor": new_cursor, "pagesRecovered": len(recovered),
                           "deduplicatedRepeatedIds": len(retried), "offlineMessageIds": [m["messageId"] for m in offline]})

    def catalog_rows(self, sku):
        return self.http("GET", CATALOG + "?" + urlencode({"q": sku}), 200)["products"]

    def a09(self):
        admin = self.login("admin")
        staff = self.login("staff")
        price = "120000.00"
        create = {"sku": ADMIN_SKU, "name": "Phụ kiện tổng hợp BE44", "category": "phu_kien",
                  "price": price, "stockQty": None, "isActive": False}
        create_faq = {"intentCode": "SHIPPING_POLICY", "subtopic": "SHIPPING_TIME",
                      "question": ADMIN_FAQ_ASK, "answerTemplate": "Nội dung giao hàng tổng hợp BE44.", "isActive": False}
        self.http("POST", PRODUCTS, 403, create, staff, "FORBIDDEN")
        self.http("POST", FAQS, 403, create_faq, staff, "FORBIDDEN")
        require(not self.catalog_rows(ADMIN_SKU) and self.fixture("""
            SELECT count(id) FROM public.faqs WHERE intent_code='SHIPPING_POLICY' AND subtopic='SHIPPING_TIME';
        """) == "0", "Denied write changed fixture or generated FAQ exists before test")
        product = self.http("POST", PRODUCTS, 201, create, admin)
        faq = self.http("POST", FAQS, 201, create_faq, admin)
        ppath, fpath = f"{PRODUCTS}/{product['id']}", f"{FAQS}/{faq['id']}"
        require(not self.catalog_rows(ADMIN_SKU), "Inactive product leaked into the public catalog")
        updated_price = "123456.00"
        updated_answer = "Thông tin giao hàng tổng hợp đã cập nhật cho BE44."
        product = self.http("PATCH", ppath, 200, {"price": updated_price, "isActive": True}, admin)
        faq = self.http("PATCH", fpath, 200, {"answerTemplate": updated_answer, "isActive": True}, admin)
        visible = self.catalog_rows(ADMIN_SKU)
        require(len(visible) == 1 and visible[0]["sku"] == ADMIN_SKU
                and Decimal(str(visible[0]["price"])) == Decimal(updated_price)
                and visible[0]["stockQty"] is None and not {"updatedAt", "createdAt", "isActive"} & visible[0].keys(),
                "Public projection, updated price or unknown stock mismatch")
        require(product["isActive"] and faq["isActive"], "Admin activation response mismatch")

        product_guest = self.guest()
        customer = self.send(product_guest, ADMIN_PRODUCT_ASK)
        require("123456 VND" in self.bot(product_guest, customer)["content"], "BOT lookup missed committed updated price")
        self.expect_prediction(customer, "PRODUCT_INFO", "AUTO_REPLY")
        faq_guest = self.guest()
        customer = self.send(faq_guest, ADMIN_FAQ_ASK)
        require(self.bot(faq_guest, customer)["content"] == updated_answer, "BOT matcher missed committed FAQ update")
        self.expect_prediction(customer, "SHIPPING_INFO", "AUTO_REPLY")

        self.http("PATCH", ppath, 200, {"isActive": False}, admin)
        self.http("PATCH", fpath, 200, {"isActive": False}, admin)
        require(not self.catalog_rows(ADMIN_SKU), "Deactivated product leaked into public catalog")
        for text, intent, audit_reason in (
            (ADMIN_PRODUCT_ASK, "PRODUCT_INFO", "DECISION_PRODUCT_NOT_FOUND"),
            (ADMIN_FAQ_ASK, "SHIPPING_INFO", "DECISION_FAQ_NOT_AVAILABLE"),
        ):
            guest = self.guest()
            ack = self.send(guest, text)
            self.wait_handoff(guest[0])
            self.expect_prediction(ack, intent, "HANDOFF")
            require(self.audits(guest[0]) == [{"event": "REQUESTED", "reason": audit_reason, "staffId": None}],
                    "Bot used a deactivated product or FAQ")
            require([m["messageId"] for m in self.messages(guest[0])] == [ack["messageId"]],
                    "Bot emitted a reply after deactivation")
        require(self.fixture(f"SELECT price,is_active FROM public.products WHERE id={sql_uuid(product['id'])};",
                             "final Admin Product row") == "123456.00|f", "Final Product state wrong")
        require(self.fixture(f"SELECT is_active,answer_template FROM public.faqs WHERE id={sql_uuid(faq['id'])};",
                             "final Admin FAQ row") == "f|" + updated_answer, "Final FAQ state wrong")

    def a10(self):
        owner = self.guest()
        other = self.guest()
        path = f"{ACK}/{owner[0]}/messages"
        before = self.state(owner[0], False)
        rows = self.messages(owner[0], False)
        self.http("GET", path, 404, auth=other[1], code="NOT_FOUND")
        self.http("GET", path, 401, auth=f"Guest {self.expired_token}", code="SESSION_EXPIRED")
        valid_payload = json.dumps({"clientMessageId": str(uuid4()), "content": "Synthetic oversized fixture"}).encode()
        oversized_payload = valid_payload + b" " * (65_537 - len(valid_payload))
        self.http("POST", path, 400, oversized_payload, owner[1], "VALIDATION_ERROR")
        # Direct HTTP reproductions of two source-level adapter findings.
        self.http("GET", path + "?afterSeq=0&limit=50", 400, auth=owner[1], code="VALIDATION_ERROR")
        self.http("POST", f"{ACK}/{owner[0]}/handoff", 400, {"reason": "Synthetic adapter probe"},
                  owner[1], "VALIDATION_ERROR")
        with Stomp(self, other[1]) as socket:
            socket.subscribe(owner[0])
            socket.next_frame("ERROR")
        require(self.state(owner[0]) == before and self.messages(owner[0]) == rows,
                "Rejected request or subscription altered the conversation")

    def outcomes(self):
        for number in range(1, 11):
            self.scenario = f"A{number:02}"
            if number == 8 and self.staff_flow is None:
                self.status[self.scenario] = "BLOCKED"
                log("A08 BLOCKED | requires successful isolated Staff flow")
                continue
            try:
                getattr(self, f"a{number:02}")()
                self.status[self.scenario] = "PASS"
                log(f"{self.scenario} PASS")
            except Exception as failure:
                self.status[self.scenario] = "FAIL"
                message = pg.scrub(str(failure), self.db.sensitive)
                log(f"{self.scenario} FAIL | {type(failure).__name__} | {message}")
        self.scenario = "POSTFLIGHT"
        staff_after = self.fixture("SELECT id,role,created_at FROM public.staff_users ORDER BY id;",
                                   "staff timestamps after")
        require(staff_after == self.staff_before, "Staff timestamps changed during locking operations")
        log("STAFF TIMESTAMP PASS | exact values unchanged | UPDATE privilege used only for row locking")


def provision(db):
    db.identity("postgres", "postgres")
    require(not any(db.resource(kind, name) for kind, name in pg.RESOURCES), "Approved name already exists")
    log("PREFLIGHT PASS | PostgreSQL 17.9 | one database and three approved names absent")
    for role, verifier in db.verifiers.items():
        db.admin(f"CREATE ROLE {role} LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE "
                 f"NOREPLICATION NOBYPASSRLS PASSWORD {pg.quote(verifier)};")
        db.record("role", role)
    db.admin(f"CREATE DATABASE {DB} WITH TEMPLATE template0 OWNER postgres;")
    db.record("database", DB)
    db.admin(f"REVOKE ALL ON DATABASE {DB} FROM PUBLIC; GRANT CONNECT ON DATABASE {DB} TO {MIGRATOR}, {APP}, {FIXTURE};")
    db.admin("REVOKE ALL ON SCHEMA public FROM PUBLIC; "
             f"GRANT USAGE, CREATE ON SCHEMA public TO {MIGRATOR}; GRANT USAGE ON SCHEMA public TO {APP}, {FIXTURE};", DB)
    for role in (MIGRATOR, APP, FIXTURE):
        db.identity(DB, role)
        db.verify_role(DB, role, role == MIGRATOR)
    log("ISOLATION PASS | exact identities, role attributes, memberships, schema ACL and CONNECT boundary")


def verify_default():
    reports = list((TARGET / "default-xml").glob("TEST-*.xml"))
    require(reports and (TARGET / "default-verify.log").is_file(), "Record a fresh Java 21 default verify first")
    totals = {field: 0 for field in ("tests", "failures", "errors", "skipped")}
    for path in reports:
        suite = ET.parse(path).getroot()
        for field in totals:
            totals[field] += int(suite.attrib[field])
    verification = (TARGET / "default-verify.log").read_text(encoding="utf-8-sig")
    require(totals["tests"] and all(totals[n] == 0 for n in ("failures", "errors", "skipped"))
            and "BUILD SUCCESS" in verification
            and all(path.stat().st_mtime >= pg.BACKEND.joinpath("pom.xml").stat().st_mtime for path in reports),
            "Default verification evidence incomplete")
    log(f"SUREFIRE XML PASS | {len(reports)} suites | {totals}")


def main():
    require(os.environ.get("BE44_RUN_APPROVED") == "yes", "Exact BE-44 disposable approval required")
    require(os.environ.get("DB_PASSWORD") and os.environ.get("JAVA_HOME"), "Set process DB_PASSWORD and Java 21 JAVA_HOME")
    verify_default()
    evidence = TARGET / f"run-{time.time_ns()}"
    evidence.mkdir(parents=True)
    log(f"EVIDENCE | {evidence}")
    # Reuse BE-43's PostgreSQL operations without invoking its entry point or targets.
    pg.EVIDENCE = evidence
    pg.RESOURCES = [("role", MIGRATOR), ("role", APP), ("role", FIXTURE), ("database", DB)]
    pg.DATABASES = {DB: (MIGRATOR, APP, FIXTURE)}
    pg.GUARDED_DBS = "('ai_chatbot_dev','ai_chatbot_test','ai_chatbot_be44_it')"
    db = pg.Verification()
    demo = Demo(db, evidence)
    java = subprocess.run([str(db.java), "-version"], env=db.env, capture_output=True, check=True, text=True)
    require(re.search(r'\bversion "21[."]', java.stderr + java.stdout), "Use Java 21")
    db.identity("postgres", "postgres")
    protected = db.protected()
    try:
        provision(db)
        db.empty(DB)
        demo.prepare_java()
        db.flyway(DB, "canonical-v1-v2", "2", "2")
        db.history(DB, 2)
        db.schema(DB)
        db.flyway(DB, "validate-rerun", "verify")
        db.acl(DB, ACL, True)
        db.verify_acl(DB, ACL, "level-a")
        demo.db.identity(DB, FIXTURE)
        demo.seed()
        demo.make_fixtures()
        with test_ml(demo) as origin, demo.backend(origin):
            demo.outcomes()
        db.verify_acl(DB, ACL, "postflight")
    except Exception as failure:
        log("LEVEL A ERROR | " + pg.scrub(f"{type(failure).__name__}: {failure}", db.sensitive))
        raise SystemExit(1)
    finally:
        try:
            demo.sanitize_backend_log()
        finally:
            try:
                db.cleanup()
            finally:
                require(protected == db.protected(), "Protected deployment catalog ACL/role metadata changed")
                log("PROTECTED PASS | maintenance-catalog snapshot unchanged | no dev/shared DB connection")
                results = {f"A{n:02}": demo.status.get(f"A{n:02}", "NOT RUN") for n in range(1, 11)}
                (evidence / "outcomes.json").write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")
    require(len(demo.status) == 10 and set(demo.status.values()) == {"PASS"}, "One or more Level A scenarios did not pass")
    log("LEVEL A PASS | 10 HTTP/PostgreSQL/STOMP scenarios | full E2E remains blocked")


if __name__ == "__main__":
    main()
