"""Run the approved BE-43 verification on two disposable PostgreSQL 17.9 databases."""

import base64
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import time
import xml.etree.ElementTree as ET
import zipfile


BACKEND = Path(__file__).resolve().parents[1]
EVIDENCE = BACKEND / "target/be43-final"
IT = "ai_chatbot_be43_it"
UPGRADE = "ai_chatbot_be43_upgrade"
APP = IT + "_app"
FIXTURE = IT + "_fixture"
UPGRADE_FIXTURE = UPGRADE + "_fixture"
DATABASES = {IT: (IT + "_migrator", APP, FIXTURE),
             UPGRADE: (UPGRADE + "_migrator", UPGRADE_FIXTURE)}
RESOURCES = [("role", role) for roles in DATABASES.values() for role in roles]
RESOURCES += [("database", db) for db in DATABASES]

SESSION = "id public_token_hash created_at expires_at"
CONV = "id customer_session_id assigned_staff_id status last_message_seq created_at updated_at"
MSG = ("id conversation_id replied_to_message_id client_message_id sequence_no "
       "sender_type sender_staff_user_id content request_payload_hash created_at")
MSG_FIXTURE = "conversation_id client_message_id sequence_no sender_type content request_payload_hash"
AUDIT = "id conversation_id staff_user_id reason event_type created_at"
PRED_WRITE = "message_id model_version_id intent_code confidence decision"
PRED = f"id {PRED_WRITE} created_at"
PRODUCT = "sku name category price stock_qty attributes_json is_active"
FAQ = "intent_code subtopic question answer_template is_active"
TRAIN = "text intent_code split source_type dataset_version"
STAFF_LOGIN = "id email role is_active password_hash"

# Each row lists the approved SELECT, INSERT and UPDATE columns, in that order.
ADMIN = {
    APP: {
        "staff_users": (STAFF_LOGIN, "", "created_at"),
        "products": (f"id {PRODUCT} created_at updated_at", PRODUCT,
                     "name category price stock_qty attributes_json is_active updated_at"),
        "faqs": (f"id {FAQ} updated_at", FAQ, f"{FAQ} updated_at"),
    },
    FIXTURE: {
        "staff_users": ("id", "email password_hash role", "role is_active"),
        "customer_sessions": ("", "public_token_hash created_at expires_at", ""),
        "products": ("", "sku name attributes_json", ""),
    },
}
CHAT = {
    APP: {
        "customer_sessions": (SESSION, SESSION, ""),
        "staff_users": (STAFF_LOGIN, "", "created_at"),
        "conversations": (CONV, CONV, "status assigned_staff_id updated_at last_message_seq"),
        "messages": (MSG, MSG, ""),
        "handoff_events": ("", AUDIT, ""),
        "intent_predictions": (PRED, PRED_WRITE, ""),
        "model_versions": ("id version", "", ""),
    },
    FIXTURE: {
        "customer_sessions": (SESSION, SESSION, "expires_at"),
        "staff_users": ("id created_at", "id email role is_active password_hash", "is_active"),
        "conversations": (CONV, CONV, "status assigned_staff_id last_message_seq"),
        "messages": (MSG, f"{MSG_FIXTURE} sender_staff_user_id", ""),
        "handoff_events": (AUDIT, "", ""),
        "intent_predictions": ("message_id", "", ""),
        "model_versions": ("id", "version", ""),
    },
}
PREDICTION = {
    APP: {
        "messages": ("id sender_type", "", ""),
        "model_versions": ("id version", "", ""),
        "intent_predictions": (PRED, PRED_WRITE, ""),
    },
    FIXTURE: {
        "customer_sessions": ("id", "public_token_hash expires_at", ""),
        "conversations": (CONV, "customer_session_id last_message_seq", ""),
        "messages": (MSG, MSG_FIXTURE, ""),
        "model_versions": ("id active", "version active", ""),
        "intent_predictions": ("id message_id", PRED_WRITE, ""),
    },
}
UPGRADE_ACL = {UPGRADE_FIXTURE: {
    "customer_sessions": ("id created_at expires_at", "public_token_hash expires_at", ""),
    "conversations": (CONV, "customer_session_id last_message_seq", ""),
    "messages": (MSG, MSG_FIXTURE, ""),
    "model_versions": ("id version active", "version", ""),
    "intent_predictions": (PRED, PRED_WRITE, ""),
    "faqs": (f"id {FAQ} updated_at", f"id {FAQ}", ""),
    "training_examples": (f"id {TRAIN} consent_verified", TRAIN, ""),
    "products": (f"id {PRODUCT} created_at updated_at", f"id {PRODUCT}", ""),
}}
SELECTORS = {
    "admin": {
        "AdminKnowledgeConsistencyIT": (
            "realSecurityChainForAllAdminOperationsAndIdenticalPublicProjection",
            "productLifecycleChecksLookupAndConcurrentCommittedSnapshots",
            "faqLifecycleChecksMatcherRendererAndConcurrentCommittedSnapshots"),
    },
    "chat": {
        "CustomerMessageIT": (
            "sameKeyRaceCreatesOneWinner", "aWaitingRetrySeesOnlyTheOutcomeOfTheFirstTransaction",
            "realSequenceInsertFailureRollsBackAndDoesNotBecomeAnIdempotencyConflict",
            "replayDoesNotRevealExistingMessagesToCrossOwnerMissingInvalidOrExpiredCredentials",
            "boundedGuestRequestsPreserveCommittedStateAndRequestId"),
        "GuestHandoffIT": (
            "manualHandoffDuringDelayedInferenceSuppressesLateAiResult",
            "delayedInferenceAfterStaffClaimPreservesHumanTakeover",
            "realAuditCheckRollsBackStatusAndUpdatedAtBeforeReturning500"),
        "StaffClaimIT": (
            "independentStaffTransactionsProduceOneSuccessAndOneConflict",
            "priorBotSurvivesRealHandoffAndClaimWhileLateBotIsSuppressed"),
        "StaffReplyIT": (
            "realCheckRollbackPreservesCounterHistoryAndEvents",
            "authorizationRunsBeforeLookupAndReplayStopsAfterLossOfAssignmentOrState",
            "actualClaimThenReplyAndGuestHistoryExposeOnlyAuthorizedCommittedMessage"),
        "MessageCreatedIT": (
            "waitsForCommitAndDropsRollbackOrCheckFailure", "botCommitReplaySuppressionAndRollbackUseExistingWritePath",
            "staffNotifiesAuthorizedSocketsWithoutCrossConversationLeak",
            "rechecksAfterSpringBufferDequeuesTheSecondFrame"),
    },
    "prediction": {"PredictionPersistenceIT": (
        "storesEveryPhoBertLabelIncludingFallback", "postgresqlEnforcesActiveUniqueForeignKeysAndPredictionChecks")},
}
OPS = ("SELECT", "INSERT", "UPDATE")
FLYWAY_HISTORY = [
    "1|V1__init_ai_chatbot.sql|159877715|t",
    "2|V2__expand_prediction_intent_labels.sql|-1092158851|t",
]
LEGACY = ("PRODUCT_SEARCH", "PRODUCT_INFO", "SHIPPING_POLICY", "RETURN_POLICY", "HUMAN_SUPPORT", "OTHER")
PHOBERT = ("COMPLAINT", "FALLBACK", "GREETING", "ORDER_STATUS", "PAYMENT_INFO", "PRODUCT_COMPARISON",
           "PRODUCT_INFO", "PRODUCT_RECOMMENDATION", "PROMOTION", "RETURN_REFUND", "SHIPPING_INFO")
PROTECTED = "('ai_chatbot_dev','ai_chatbot_test')"
GUARDED_DBS = "('ai_chatbot_dev','ai_chatbot_test','ai_chatbot_be43_it','ai_chatbot_be43_upgrade')"

FLYWAY_SOURCE = """
import org.flywaydb.core.Flyway;

class Be43Flyway {
    public static void main(String[] args) {
        var config = Flyway.configure().dataSource(System.getenv("DB_URL"), System.getenv("DB_USERNAME"),
                System.getenv("DB_PASSWORD")).locations("classpath:db/migration")
                .defaultSchema("public").schemas("public").createSchemas(false)
                .baselineOnMigrate(false).outOfOrder(false).cleanDisabled(true).validateMigrationNaming(true);
        if (!args[0].equals("verify")) {
            int expected = Integer.parseInt(args[1]);
            var result = config.target(args[0]).load().migrate();
            if (!result.success || result.migrationsExecuted != expected) {
                throw new IllegalStateException("Unexpected migration count " + result.migrationsExecuted);
            }
            System.out.println("BE43 MIGRATED | target=" + args[0] + " | count=" + result.migrationsExecuted);
        } else {
            var flyway = config.load();
            flyway.validate();
            var result = flyway.migrate();
            if (!result.success || result.migrationsExecuted != 0) {
                throw new IllegalStateException("Unexpected migration on rerun");
            }
            System.out.println("BE43 VALIDATE PASS | rerun=0");
        }
    }
}
"""


def demand(condition, message):
    if not condition:
        raise RuntimeError(message)


def quote(value):
    return "'" + value.replace("'", "''") + "'"


def emit(message):
    print(message, flush=True)


def scrub(text, secrets_to_hide):
    for value in secrets_to_hide:
        if value:
            text = text.replace(value, "[REDACTED]")
    return re.sub(r"(?<![\w-])(?:st_|gt_)?[A-Za-z0-9_-]{43}(?![\w-])", "[REDACTED]", text)


def scram(password):
    salt = secrets.token_bytes(16)
    salted = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, 4096)
    client = hmac.digest(salted, b"Client Key", "sha256")
    stored = hashlib.sha256(client).digest()
    server = hmac.digest(salted, b"Server Key", "sha256")
    salt64, stored64, server64 = (base64.b64encode(value).decode("ascii") for value in (salt, stored, server))
    return f"SCRAM-SHA-256$4096:{salt64}${stored64}:{server64}"


def verify_environment():
    # Refuse provisioning if an unexpected local environment might redirect tools or targets.
    demand(os.environ.get("BE43_RUN_APPROVED") == "yes", "Exact BE-43 Gate 1 approval is required")
    demand(os.environ.get("DB_PASSWORD"), "Provide provisioning credential via process DB_PASSWORD")
    demand(os.environ.get("JAVA_HOME"), "Set process JAVA_HOME to Java 21")
    demand((BACKEND / "target/chatbot-backend-0.1.0.jar").is_file(), "Run the default verify first")


class Verification:
    def __init__(self):
        self.passwords = {name: secrets.token_urlsafe(32) for kind, name in RESOURCES if kind == "role"}
        self.passwords["postgres"] = os.environ["DB_PASSWORD"]
        self.verifiers = {name: scram(password) for name, password in self.passwords.items() if name != "postgres"}
        self.sensitive = list(self.passwords.values()) + list(self.verifiers.values())
        self.created = []
        self.env = {key: value for key, value in os.environ.items() if not key.upper().startswith((
            "DB_", "FLYWAY_", "PG", "SPRING_", "SERVER_", "BE", "ML_", "CHATBOT_", "AI_PROCESSING_"))}
        self.psql_path = Path(os.environ.get("BE43_PG_BIN", r"C:\Program Files\PostgreSQL\17\bin")) / "psql.exe"
        self.java = Path(os.environ["JAVA_HOME"]) / "bin/java.exe"

    def run(self, command, env, log, timeout):
        emit("COMMAND | " + subprocess.list2cmdline([str(arg) for arg in command]))
        result = subprocess.run(command, cwd=BACKEND, env=self.env | env, capture_output=True,
                                text=True, encoding="utf-8", errors="replace", timeout=timeout)
        output = scrub(result.stdout + result.stderr, self.sensitive)
        (EVIDENCE / log).write_text(output, encoding="utf-8")
        for line in output.splitlines():
            if re.search(r"BE43 |Tests run: \d+, Failures:|BUILD (?:SUCCESS|FAILURE)", line):
                emit(line)
        return result.returncode

    def sql(self, db, role, statement, expected_error=None):
        command = [str(self.psql_path), "-XqAtw", "-v", "ON_ERROR_STOP=1", "-v", "VERBOSITY=verbose",
                   "-h", "127.0.0.1", "-p", "5432", "-U", role, "-d", db, "-f", "-"]
        env = self.env | {"PGPASSWORD": self.passwords[role], "PGCONNECT_TIMEOUT": "5", "PGCLIENTENCODING": "UTF8",
                          "PGAPPNAME": "be43-verification", "PGOPTIONS": "-c lock_timeout=5s -c statement_timeout=25s"}
        result = subprocess.run(command, cwd=BACKEND, env=env, input=statement, capture_output=True, timeout=40,
                                text=True, encoding="utf-8", errors="replace")
        if expected_error:
            demand(result.returncode and re.search(rf"ERROR:\s+{expected_error}:", result.stderr),
                   f"Expected SQLSTATE {expected_error} on {db}/{role}: " + scrub(result.stderr, self.sensitive))
        else:
            demand(result.returncode == 0, f"psql failed on {db}/{role}: " + scrub(result.stderr, self.sensitive))
        return result.stdout.strip()

    def identity(self, db, role):
        actual = self.sql(db, role, """
            SELECT current_database()||'/'||current_user||'/'||session_user||'/'||
                   host(inet_server_addr())||':'||inet_server_port()||'/'||current_setting('server_version');
        """)
        demand(actual == f"{db}/{role}/{role}/127.0.0.1:5432/17.9", f"Unexpected connection identity: {actual}")

    def admin(self, statement, db="postgres"):
        return self.sql(db, "postgres", statement)

    def resource(self, kind, name):
        if kind == "database":
            return self.admin(f"SELECT oid,pg_get_userbyid(datdba) FROM pg_database WHERE datname={quote(name)};")
        return self.admin(f"SELECT oid FROM pg_roles WHERE rolname={quote(name)};")

    def record(self, kind, name):
        identity = self.resource(kind, name)
        expected = r"\d+\|postgres" if kind == "database" else r"\d+"
        demand(re.fullmatch(expected, identity), f"Failed to record {kind} {name}")
        self.created.append((kind, name, identity))
        emit(f"CREATED | {kind} {name} | {identity}")

    def provision(self):
        self.identity("postgres", "postgres")
        demand(not any(self.resource(kind, name) for kind, name in RESOURCES), "Approved name already exists")
        emit("PREFLIGHT PASS | PostgreSQL 17.9 | both databases and five roles absent")
        for role, verifier in self.verifiers.items():
            self.admin(f"CREATE ROLE {role} LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE "
                       f"NOREPLICATION NOBYPASSRLS PASSWORD {quote(verifier)};")
            self.record("role", role)
        for db, roles in DATABASES.items():
            self.admin(f"CREATE DATABASE {db} WITH TEMPLATE template0 OWNER postgres;")
            self.record("database", db)
            migrator, *users = roles
            self.admin(f"REVOKE ALL ON DATABASE {db} FROM PUBLIC; "
                       f"GRANT CONNECT ON DATABASE {db} TO {', '.join(roles)};")
            self.admin("REVOKE ALL ON SCHEMA public FROM PUBLIC; "
                       f"GRANT USAGE, CREATE ON SCHEMA public TO {migrator}; "
                       f"GRANT USAGE ON SCHEMA public TO {', '.join(users)};", db)
            for role in roles:
                self.identity(db, role)
                self.verify_role(db, role, role == migrator)

    def verify_role(self, db, role, migrate=False):
        result = self.sql(db, role, f"""
            SELECT rolcanlogin AND NOT (rolinherit OR rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)
            AND NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member=r.oid OR roleid=r.oid)
            AND NOT has_database_privilege(current_user,current_database(),'CREATE,TEMPORARY')
            AND has_schema_privilege(current_user,'public','USAGE')
            AND has_schema_privilege(current_user,'public','CREATE') = {str(migrate).lower()}
            AND (SELECT array_agg(datname) FILTER (WHERE has_database_privilege(current_user,oid,'CONNECT'))
                 FROM pg_database WHERE datname IN {GUARDED_DBS}) = ARRAY[current_database()]::name[]
            FROM pg_roles r WHERE rolname=current_user;
        """)
        demand(result == "t", f"Effective role or database scope mismatch: {db}/{role}")

    def acl(self, db, matrix, grant):
        statements = []
        for role, tables in matrix.items():
            for table, privileges in tables.items():
                for action, columns in zip(OPS, privileges):
                    if columns:
                        verb, direction = ("GRANT", "TO") if grant else ("REVOKE", "FROM")
                        statements.append(f"{verb} {action} ({', '.join(columns.split())}) "
                                          f"ON public.{table} {direction} {role};")
        self.admin("BEGIN;\n" + "\n".join(statements) + "\nCOMMIT;", db)

    def verify_acl(self, db, matrix, phase):
        for role, tables in matrix.items():
            self.identity(db, role)
            self.verify_role(db, role)
            expected = sorted((action, table, column) for table, permissions in tables.items()
                              for action, columns in zip(OPS, permissions) for column in columns.split())
            raw = self.sql(db, role, """
                SELECT concat_ws('|', op, c.relname, a.attname)
                FROM pg_class c JOIN pg_attribute a ON a.attrelid=c.oid
                CROSS JOIN (VALUES ('SELECT'),('INSERT'),('UPDATE'),('REFERENCES')) AS ops(op)
                WHERE c.relnamespace='public'::regnamespace AND c.relkind='r'
                  AND a.attnum>0 AND NOT a.attisdropped
                  AND has_column_privilege(current_user,c.oid,a.attnum,op);
            """)
            actual = sorted(tuple(line.split("|")) for line in raw.splitlines())
            demand(actual == expected, f"ACL mismatch {phase}/{role}: {sorted(set(actual) ^ set(expected))}")
            table_rights = self.sql(db, role, """
                SELECT concat_ws('|', op, c.relname) FROM pg_class c
                CROSS JOIN (VALUES ('SELECT'),('INSERT'),('UPDATE'),('DELETE'),('TRUNCATE'),('TRIGGER'),('REFERENCES')) ops(op)
                WHERE c.relnamespace='public'::regnamespace AND c.relkind='r' AND has_table_privilege(current_user,c.oid,op);
            """)
            demand(not table_rights, f"Unexpected table-wide grants for {phase}/{role}: {table_rights}")
            (EVIDENCE / f"{phase}-{role}-acl.json").write_text(json.dumps(actual, indent=2) + "\n", encoding="utf-8")
            for blocked in ("SELECT version FROM public.flyway_schema_history",
                            "CREATE TABLE public.be43_denied(id integer)",
                            "UPDATE public.staff_users SET password_hash='synthetic' WHERE false",
                            "UPDATE public.messages SET content='synthetic' WHERE false",
                            "DELETE FROM public.products WHERE false", "TRUNCATE public.faqs"):
                self.sql(db, role, f"BEGIN; {blocked}; ROLLBACK;", expected_error="42501")
            emit(f"ACL PASS | {phase}/{role} | {len(actual)} exact column grants | denied DDL/history/credential/message/DELETE/TRUNCATE")

    def prepare_flyway(self):
        libraries = EVIDENCE / "flyway-lib"
        libraries.mkdir(exist_ok=True)
        with zipfile.ZipFile(BACKEND / "target/chatbot-backend-0.1.0.jar") as jar:
            for entry in jar.namelist():
                if entry.startswith("BOOT-INF/lib/") and entry.endswith(".jar"):
                    (libraries / Path(entry).name).write_bytes(jar.read(entry))
        (EVIDENCE / "Be43Flyway.java").write_text(FLYWAY_SOURCE, encoding="utf-8")

    def flyway(self, db, log, *arguments):
        migrator = DATABASES[db][0]
        self.identity(db, migrator)
        env = {"DB_URL": f"jdbc:postgresql://127.0.0.1:5432/{db}?connectTimeout=5&socketTimeout=30",
               "DB_USERNAME": migrator, "DB_PASSWORD": self.passwords[migrator]}
        classpath = os.pathsep.join((str(EVIDENCE / "flyway-lib/*"), str(BACKEND / "target/classes")))
        command = [str(self.java), "--class-path", classpath, str(EVIDENCE / "Be43Flyway.java"), *arguments]
        demand(self.run(command, env, log + ".log", 60) == 0, f"Flyway failed: {log}.log")

    def history(self, db, versions):
        migrator = DATABASES[db][0]
        history = self.sql(db, migrator, """
            SELECT version, script, checksum, success, installed_by
            FROM public.flyway_schema_history ORDER BY installed_rank;
        """)
        demand(history.splitlines() == [f"{row}|{migrator}" for row in FLYWAY_HISTORY[:versions]],
               f"Flyway history mismatch {db}: {history}")
        emit(f"HISTORY PASS | {db} | " + " / ".join(history.splitlines()))

    def schema(self, db):
        role = DATABASES[db][0]
        raw = self.sql(db, role, """
            WITH tables AS (
                SELECT oid, relname FROM pg_class
                WHERE relnamespace='public'::regnamespace AND relkind='r' AND relname<>'flyway_schema_history'
            )
            SELECT jsonb_build_object(
                'tables', (SELECT jsonb_agg(relname ORDER BY relname) FROM tables),
                'constraints', (SELECT jsonb_object_agg(t.relname||'.'||conname,pg_get_constraintdef(c.oid))
                                FROM pg_constraint c JOIN tables t ON t.oid=c.conrelid),
                'indexes', (SELECT jsonb_object_agg(ic.relname,pg_get_indexdef(i.indexrelid))
                            FROM pg_index i JOIN pg_class ic ON ic.oid=i.indexrelid JOIN tables t ON t.oid=i.indrelid)
            );
        """)
        data = json.loads(raw)
        expected_tables = sorted(("customer_sessions", "conversations", "messages", "staff_users", "handoff_events",
                                  "intent_predictions", "model_versions", "products", "faqs", "training_examples"))
        demand(data["tables"] == expected_tables and len(data["constraints"]) == 63 and len(data["indexes"]) == 27,
               f"Unexpected schema inventory {db}")
        (EVIDENCE / f"{db}-schema.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
        emit(f"SCHEMA PASS | {db} | 10 business tables | 63 constraints | 27 indexes")
        return data

    def empty(self, db):
        count = self.sql(db, DATABASES[db][0], "SELECT count(*) FROM pg_tables WHERE schemaname='public';")
        demand(count == "0", f"Initial schema not empty: {db}")

    def legacy_snapshot(self):
        selects = {
            "customer_sessions": "id,created_at,expires_at FROM public.customer_sessions",
            "conversations": "id,customer_session_id,assigned_staff_id,status,last_message_seq,created_at,updated_at FROM public.conversations",
            "messages": "id,conversation_id,replied_to_message_id,client_message_id,sequence_no,sender_type,sender_staff_user_id,content,request_payload_hash,created_at FROM public.messages",
            "model_versions": "id,version,active FROM public.model_versions",
            "intent_predictions": "id,message_id,model_version_id,intent_code,confidence,decision,created_at FROM public.intent_predictions",
            "faqs": "id,intent_code,subtopic,question,answer_template,is_active,updated_at FROM public.faqs WHERE subtopic='BE43_LEGACY_FIXTURE'",
            "training_examples": "id,text,intent_code,split,source_type,dataset_version,consent_verified FROM public.training_examples",
        }
        return self.sql(UPGRADE, UPGRADE_FIXTURE, "\n".join(
            f"SELECT row_to_json(x) FROM (SELECT {select}) x;" for select in selects.values()))

    def make_legacy_fixture(self):
        self.sql(UPGRADE, UPGRADE_FIXTURE, r"""
            BEGIN;
            INSERT INTO public.customer_sessions(public_token_hash,expires_at)
            VALUES (repeat('a',64),now()+interval '2 hours') RETURNING id AS session_id
            \gset
            INSERT INTO public.conversations(customer_session_id,last_message_seq)
            VALUES (:'session_id',1) RETURNING id AS conversation_id
            \gset
            INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
            VALUES (:'conversation_id',gen_random_uuid(),1,'CUSTOMER','Synthetic BE43 upgrade',repeat('b',64))
            RETURNING id AS message_id
            \gset
            INSERT INTO public.model_versions(version) VALUES ('be43-legacy') RETURNING id AS model_id
            \gset
            INSERT INTO public.intent_predictions(message_id,model_version_id,intent_code,confidence,decision)
            VALUES (:'message_id',:'model_id','PRODUCT_SEARCH',0.62500,'CLARIFY');
            INSERT INTO public.faqs(intent_code,subtopic,question,answer_template)
            VALUES ('SHIPPING_POLICY','BE43_LEGACY_FIXTURE','Synthetic question','Synthetic answer');
            INSERT INTO public.training_examples(text,intent_code,split,source_type,dataset_version)
            VALUES ('Synthetic BE43 training','OTHER','train','synthetic','be43');
            COMMIT;
        """)

    def taxonomy(self):
        labels = ", ".join(quote(label) for label in sorted(set(LEGACY) | set(PHOBERT)))
        accepted = self.sql(UPGRADE, UPGRADE_FIXTURE, f"""
            BEGIN;
            WITH labels AS (SELECT unnest(ARRAY[{labels}]) AS label),
            rows AS (
                INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
                SELECT c.id,gen_random_uuid(),1+row_number() OVER (ORDER BY label),'CUSTOMER',label,repeat('b',64)
                FROM public.conversations c CROSS JOIN labels
                RETURNING id,content
            ), predictions AS (
                INSERT INTO public.intent_predictions(message_id,model_version_id,intent_code,confidence,decision)
                SELECT rows.id, m.id, rows.content,0.55555,'CLARIFY' FROM rows CROSS JOIN public.model_versions m
                RETURNING intent_code
            )
            SELECT string_agg(intent_code,',' ORDER BY intent_code) FROM predictions;
            ROLLBACK;
        """)
        expected = sorted(set(LEGACY) | set(PHOBERT))
        demand(accepted.split(",") == expected and len(expected) == 16, "V2 accepted-labelling set mismatch")
        bad_prediction = """
            WITH new_message AS (
                INSERT INTO public.messages(conversation_id,client_message_id,sequence_no,sender_type,content,request_payload_hash)
                SELECT id,gen_random_uuid(),2,'CUSTOMER','Synthetic bad label',repeat('b',64) FROM public.conversations RETURNING id
            )
            INSERT INTO public.intent_predictions(message_id,model_version_id,intent_code,confidence,decision)
            SELECT n.id,m.id,'UNSUPPORTED',0.5,'CLARIFY' FROM new_message n CROSS JOIN public.model_versions m;
        """
        for probe in (bad_prediction, """
            INSERT INTO public.faqs(intent_code,subtopic,question,answer_template)
            VALUES ('COMPLAINT','BE43_DENIED','Synthetic question','Synthetic answer');
        """, """
            INSERT INTO public.training_examples(text,intent_code,split,source_type,dataset_version)
            VALUES ('Synthetic denied','COMPLAINT','train','synthetic','be43');
        """):
            self.sql(UPGRADE, UPGRADE_FIXTURE, f"BEGIN; {probe} ROLLBACK;", expected_error="23514")
        emit("TAXONOMY PASS | all 16 accepted in PostgreSQL | invalid prediction and new FAQ/Training labels denied")

    def verify_seed(self):
        self.identity(UPGRADE, UPGRADE_FIXTURE)
        dataset = r"""
            BEGIN;
            DO $target$ BEGIN
                IF current_database()<>'ai_chatbot_be43_upgrade'
                    OR current_user<>'ai_chatbot_be43_upgrade_fixture' OR session_user<>current_user
                    OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet OR inet_server_port()<>5432
                    OR current_schema()<>'public' THEN
                    RAISE EXCEPTION 'BE43 seed target mismatch';
                END IF;
            END $target$;
            \i scripts/seed/electronics-retail-v2.1.0.sql
        """
        products = f"jsonb_to_recordset(current_setting('be10.dataset')::jsonb->'products') x({PRODUCT_TYPES})"
        faqs = f"jsonb_to_recordset(current_setting('be10.dataset')::jsonb->'faqs') x({FAQ_TYPES})"
        demand(self.sql(UPGRADE, UPGRADE_FIXTURE, dataset + f"""
            SELECT current_setting('be10.dataset')::jsonb->>'classification',
                   current_setting('be10.dataset')::jsonb->>'source_version',
                   (SELECT count(DISTINCT sku) FROM {products}),
                   (SELECT count(DISTINCT (intent_code,subtopic)) FROM {faqs});
            ROLLBACK;
        """) == "DEMO_DATASET|electronics-retail-v2.1.0|28|36", "Unexpected canonical source")
        product_columns = ", ".join(PRODUCT.split())
        faq_columns = ", ".join(FAQ.split())
        self.sql(UPGRADE, UPGRADE_FIXTURE, dataset + f"""
            INSERT INTO public.products(id,{product_columns})
                SELECT coalesce(id,gen_random_uuid()),{product_columns} FROM {products};
            INSERT INTO public.faqs(id,{faq_columns})
                SELECT coalesce(id,gen_random_uuid()),{faq_columns} FROM {faqs};
            COMMIT;
        """)
        product_match = " AND ".join(f"p.{col} IS NOT DISTINCT FROM x.{col}" for col in PRODUCT.split())
        faq_match = " AND ".join(f"f.{col} IS NOT DISTINCT FROM x.{col}" for col in FAQ.split())
        actual = self.sql(UPGRADE, UPGRADE_FIXTURE, dataset + f"""
            SELECT (SELECT count(p.id) FROM {products} JOIN public.products p ON p.sku=x.sku
                    WHERE {product_match} AND p.stock_qty IS NULL AND (x.id IS NULL OR p.id=x.id)),
                   (SELECT count(f.id) FROM {faqs} JOIN public.faqs f ON f.intent_code=x.intent_code AND f.subtopic=x.subtopic
                    WHERE {faq_match} AND (x.id IS NULL OR f.id=x.id)),
                   (SELECT count(id) FROM public.products),
                   (SELECT count(id) FROM public.faqs);
            ROLLBACK;
        """)
        demand(actual == "28|36|28|37", "Canonical committed rows or fixture totals differ: " + actual)
        emit("SEED PASS | fresh connection | 28/28 products with NULL stock | 36/36 FAQs | stable keys and payload match | one separate legacy FAQ")

    def migrations(self):
        self.prepare_flyway()
        self.empty(IT)
        self.flyway(IT, "clean-migrate", "2", "2")
        self.history(IT, 2)
        clean = self.schema(IT)
        self.flyway(IT, "clean-validate-rerun", "verify")

        self.empty(UPGRADE)
        self.flyway(UPGRADE, "upgrade-v1", "1", "1")
        self.history(UPGRADE, 1)
        v1 = self.schema(UPGRADE)
        migrator = DATABASES[UPGRADE][0]
        history_query = "SELECT row_to_json(h) FROM public.flyway_schema_history h WHERE version='1';"
        v1_history = self.sql(UPGRADE, migrator, history_query)
        self.acl(UPGRADE, UPGRADE_ACL, True)
        self.verify_acl(UPGRADE, UPGRADE_ACL, "upgrade")
        self.make_legacy_fixture()
        before = self.legacy_snapshot()
        demand(len(before.splitlines()) == 7, "Legacy committed fixture graph incomplete")
        self.flyway(UPGRADE, "upgrade-v2", "2", "1")
        self.history(UPGRADE, 2)
        upgraded = self.schema(UPGRADE)
        demand(upgraded == clean, "Clean and upgraded schema definitions differ")
        changed = {key for key in v1["constraints"] if v1["constraints"][key] != upgraded["constraints"].get(key)}
        demand(changed == {"intent_predictions.ck_intent_predictions_intent"}
               and v1["indexes"] == upgraded["indexes"], "V2 affected unexpected schema objects")
        demand(before == self.legacy_snapshot() and v1_history == self.sql(UPGRADE, migrator, history_query),
               "Upgrade mutated legacy data or history")
        emit("UPGRADE PASS | same IDs, FK, row values and V1 history | V2 changes only prediction-intent CHECK")
        self.flyway(UPGRADE, "upgrade-validate-rerun", "verify")
        self.taxonomy()
        self.verify_seed()
        demand(before == self.legacy_snapshot(), "Seed or taxonomy altered existing legacy fixture")
        emit("LEGACY PASS | upgrade fixtures unchanged after taxonomy probes and seed")
        self.acl(UPGRADE, UPGRADE_ACL, False)
        self.verify_acl(UPGRADE, {UPGRADE_FIXTURE: {}}, "upgrade-revoked")

    def timestamp_snapshot(self):
        return dict(line.split("|") for line in self.sql(IT, DATABASES[IT][0], """
            SELECT id,extract(epoch FROM created_at) FROM public.staff_users ORDER BY id;
        """).splitlines())

    def verify_timestamps(self, before, phase):
        after = self.timestamp_snapshot()
        demand(all(after.get(key) == value for key, value in before.items()), f"Staff timestamps changed during {phase}")
        if phase in ("admin", "chat"):
            path = BACKEND / "target/be43-final/staff-created-at.expected"
            observed = dict(line.split("|") for line in path.read_text(encoding="utf-8").splitlines())
            demand(observed, f"No timestamp probes from {phase}")
            ids = ", ".join(quote(user_id) for user_id in observed)
            actual = self.sql(IT, DATABASES[IT][0], f"""
                SELECT id,created_at AT TIME ZONE 'UTC'
                FROM public.staff_users WHERE id IN ({ids});
            """)
            from datetime import datetime, timezone
            rows = {key: datetime.fromisoformat(value).replace(tzinfo=timezone.utc)
                    for key, value in (line.split("|") for line in actual.splitlines())}
            demand(rows == {key: datetime.fromisoformat(value) for key, value in observed.items()},
                   f"New Staff timestamp changed in {phase}")
            shutil.copyfile(path, EVIDENCE / f"{phase}-staff-created-at.expected")
        emit(f"TIMESTAMP PASS | {phase} | existing Staff created_at unchanged")

    def integration(self):
        for phase, matrix in (("admin", ADMIN), ("chat", CHAT), ("prediction", PREDICTION)):
            before = self.timestamp_snapshot()
            self.acl(IT, matrix, True)
            self.verify_acl(IT, matrix, phase)
            selectors = ",".join(suite + "#" + "+".join(methods) for suite, methods in SELECTORS[phase].items())
            env = {"DB_URL": f"jdbc:postgresql://127.0.0.1:5432/{IT}", "DB_USERNAME": APP,
                   "DB_PASSWORD": self.passwords[APP], "BE43_POSTGRES_IT": "true",
                   "BE43_FIXTURE_USERNAME": FIXTURE, "BE43_FIXTURE_PASSWORD": self.passwords[FIXTURE]}
            command = ["cmd.exe", "/d", "/v:off", "/c", "mvnw.cmd", "-o", "-B", "-ntp",
                       "-Ppostgres-it", "-Dtest=Be43NoDefaultTests", "-Dsurefire.failIfNoSpecifiedTests=false",
                       f"-Dit.test={selectors}", "verify"]
            started = time.time_ns()
            status = self.run(command, env, f"{phase}-failsafe.log", 400)
            reports = EVIDENCE / f"{phase}-xml"
            reports.mkdir(exist_ok=True)
            for test in SELECTORS[phase]:
                for xml in (BACKEND / "target/failsafe-reports").glob(f"TEST-*.{test}.xml"):
                    if xml.stat().st_mtime_ns >= started:
                        (reports / xml.name).write_text(scrub(xml.read_text(encoding="utf-8"), self.sensitive), encoding="utf-8")
            demand(status == 0 and len(list(reports.glob("TEST-*.xml"))) == len(SELECTORS[phase]),
                   f"{phase} Failsafe failed or did not produce all fresh XML reports")
            count = 0
            for report in reports.glob("TEST-*.xml"):
                suite = ET.parse(report).getroot()
                methods = {re.split(r"[\[(]", case.attrib["name"], maxsplit=1)[0] for case in suite.findall("testcase")}
                name = suite.attrib["name"].rsplit(".", 1)[-1]
                demand(methods == set(SELECTORS[phase][name])
                       and all(suite.attrib[attr] == "0" for attr in ("failures", "errors", "skipped")),
                       f"Unexpected Failsafe selectors or results in {report.name}")
                count += int(suite.attrib["tests"])
            emit(f"FAILSAFE XML PASS | {phase} | {count} executions | exact selectors | 0 failures/errors/skipped")
            self.verify_timestamps(before, phase)
            self.acl(IT, matrix, False)
            self.verify_acl(IT, {APP: {}, FIXTURE: {}}, f"{phase}-revoked")

    def protected(self):
        return self.admin(f"""
            SELECT datname,oid,datdba,datacl::text FROM pg_database WHERE datname IN {PROTECTED} ORDER BY datname;
            SELECT rolname,oid,rolsuper,rolinherit,rolcreaterole,rolcreatedb,rolcanlogin,rolreplication,rolbypassrls
            FROM pg_roles WHERE rolname IN ('ai_chatbot_app','ai_chatbot_migrator',
                'ai_chatbot_test_app','ai_chatbot_test_migrator') ORDER BY rolname;
            SELECT d.datname,r.rolname,has_database_privilege(r.oid,d.oid,'CONNECT')
            FROM pg_database d CROSS JOIN pg_roles r WHERE d.datname IN {PROTECTED}
              AND r.rolname IN ('ai_chatbot_app','ai_chatbot_migrator','ai_chatbot_test_app','ai_chatbot_test_migrator')
            ORDER BY d.datname,r.rolname;
        """)

    def cleanup(self):
        errors = []
        for kind, name, identity in reversed(self.created):
            try:
                demand(self.resource(kind, name) == identity, f"Refusing cleanup: name/OID/owner changed for {name}")
                self.admin(f"DROP {kind.upper()} {name};")
                oid = identity.split("|")[0]
                catalog = "pg_database" if kind == "database" else "pg_roles"
                demand(not self.resource(kind, name) and not self.admin(f"SELECT oid FROM {catalog} WHERE oid={oid};"),
                       f"Resource still present: {name}/{oid}")
                emit(f"DROPPED AND VERIFIED ABSENT | {kind} {name} | OID {oid}")
            except Exception as error:
                errors.append(str(error))
        demand(not errors, "Cleanup incomplete: " + " / ".join(errors))

    def execute(self):
        self.identity("postgres", "postgres")
        protected = self.protected()
        try:
            self.provision()
            for db, roles in DATABASES.items():
                for index, role in enumerate(roles):
                    self.verify_role(db, role, index == 0)
            emit("ISOLATION PASS | each disposable identity CONNECT only on its target among BE-43 and protected dev/test")
            self.migrations()
            self.integration()
        finally:
            try:
                self.cleanup()
            finally:
                demand(protected == self.protected(), "Protected database catalog ACL/role snapshot changed")
                emit("PROTECTED PASS | dev/shared database and deployment-role catalog snapshot unchanged")


PRODUCT_TYPES = (
    "id uuid, sku varchar, name varchar, category varchar, price numeric, stock_qty integer, "
    "attributes_json jsonb, is_active boolean"
)
FAQ_TYPES = "id uuid, intent_code varchar, subtopic varchar, question text, answer_template text, is_active boolean"


def main():
    global EVIDENCE
    verify_environment()
    EVIDENCE = EVIDENCE / f"run-{time.time_ns()}"
    EVIDENCE.mkdir(parents=True)
    emit(f"EVIDENCE | {EVIDENCE}")
    check = Verification()
    version = subprocess.run([str(check.java), "-version"], env=check.env, capture_output=True, text=True, check=True)
    demand(re.search(r'\bversion "21[."]', version.stderr + version.stdout), "Use Java 21")
    check.execute()
    emit("BE43 POSTGRES VERIFICATION PASS")


if __name__ == "__main__":
    main()
