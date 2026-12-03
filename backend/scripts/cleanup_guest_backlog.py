"""Back up and soft-close only unassigned WAITING_AGENT Guest conversations on the local demo DB."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import subprocess
from uuid import UUID

ROOT = Path(__file__).resolve().parents[2]
PSQL = Path(r'C:\Program Files\PostgreSQL\17\bin\psql.exe')
STATS = """
SELECT json_build_object(
 'total', count(*),
 'guest', count(*) FILTER (WHERE s.customer_id IS NULL),
 'customer', count(*) FILTER (WHERE s.customer_id IS NOT NULL),
 'waiting', count(*) FILTER (WHERE c.status='WAITING_AGENT'),
 'active', count(*) FILTER (WHERE c.status='AGENT_ACTIVE'),
 'eligible', count(*) FILTER (WHERE s.customer_id IS NULL AND c.status='WAITING_AGENT' AND c.assigned_staff_id IS NULL),
 'byStatus', (SELECT json_object_agg(status,n) FROM (SELECT status,count(*) n FROM public.conversations GROUP BY status) q),
 'messages', (SELECT count(*) FROM public.messages),
 'customers', (SELECT count(*) FROM public.customers),
 'sessions', (SELECT count(*) FROM public.customer_sessions))
FROM public.conversations c JOIN public.customer_sessions s ON s.id=c.customer_session_id;
"""


def run(apply, conversation_ids=None):
    credential = os.environ.get('DB_PASSWORD')
    if not credential:
        raise SystemExit('DB_PASSWORD is required in the local environment. Do not put it in command arguments.')
    env = dict(os.environ, PGPASSWORD=credential, PGCLIENTENCODING='UTF8')
    stamp = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    folder = ROOT / 'backend/target' / ('guest-cleanup-' + stamp)
    folder.mkdir(parents=True, exist_ok=False)
    report = {'database':'ai_chatbot_dev','host':'127.0.0.1','role':'ai_chatbot_app','utc':stamp,'committed':False}
    args = [str(PSQL),'-X','-w','-q','-A','-t','-v','ON_ERROR_STOP=1','-h','127.0.0.1',
            '-U','ai_chatbot_app','-d','ai_chatbot_dev']
    process = subprocess.Popen(args, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                               text=True, encoding='utf-8', env=env, bufsize=1)

    def sql(query):
        process.stdin.write(query + "\nSELECT 'QA_BOUNDARY';\n")
        process.stdin.flush()
        lines = []
        while True:
            line = process.stdout.readline()
            if not line:
                raise RuntimeError('psql failed before boundary: ' + process.stderr.read()[:1200])
            if line.strip() == 'QA_BOUNDARY': return lines
            if line.strip(): lines.append(line.strip())

    try:
        sql("BEGIN; SET LOCAL lock_timeout='5s'; SET LOCAL statement_timeout='30s';")
        identity = sql("SELECT current_database() || '/' || current_user;")[0]
        if identity != 'ai_chatbot_dev/ai_chatbot_app': raise RuntimeError('Unexpected database identity')
        report['schema'] = [json.loads(row) for row in sql("""
            SELECT row_to_json(q) FROM (SELECT table_name,column_name,data_type FROM information_schema.columns
            WHERE table_schema='public' AND table_name IN ('conversations','customer_sessions','handoff_events')
            ORDER BY table_name,ordinal_position) q;
            """)]
        report['before'] = json.loads(sql(STATS)[0])
        if not apply:
            sql('ROLLBACK;')
            print(json.dumps(report['before']))
            return
        # Account attachment locks customer_sessions. Claim/send lock conversations.
        # Holding both rows prevents any of those operations from changing eligibility until COMMIT.
        # A caller may restrict a later QA teardown to IDs that it created itself.
        # The Guest/unassigned/waiting guards remain mandatory for both selection and UPDATE.
        restricted = '' if conversation_ids is None else ' AND c.id=ANY(ARRAY[' + ','.join(
            "'"+str(UUID(value))+"'" for value in conversation_ids) + ']::uuid[])'
        rows = [json.loads(row) for row in sql("""
            SELECT row_to_json(q) FROM (SELECT c.*,s.customer_id AS customer_id_at_backup
            FROM public.customer_sessions s JOIN public.conversations c ON c.customer_session_id=s.id
            WHERE s.customer_id IS NULL AND c.status='WAITING_AGENT' AND c.assigned_staff_id IS NULL
            %s
            ORDER BY s.id,c.id FOR NO KEY UPDATE OF s,c) q;
            """ % restricted)]
        backup = folder / 'conversations-before.jsonl'
        data = ''.join(json.dumps(row,ensure_ascii=False)+'\n' for row in rows).encode('utf-8')
        with backup.open('xb') as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
        assert all(r['customer_id_at_backup'] is None and r['assigned_staff_id'] is None
                   and r['status']=='WAITING_AGENT' for r in rows)
        report['backup'] = str(backup)
        report['backupSha256'] = hashlib.sha256(data).hexdigest()
        report['lockedCandidates'] = len(rows)
        # Persist backup metadata before the first UPDATE. Any subsequent failure rolls back the DB transaction.
        (folder/'report.json').write_text(json.dumps(report,indent=2), encoding='utf-8')
        # IDs are parsed as UUID values from the locked rows, never interpolated from user input.
        selected_ids = 'ARRAY[' + ','.join("'"+str(UUID(row['id']))+"'" for row in rows) + ']::uuid[]'
        updated = sql("""
            WITH changed AS (
              UPDATE public.conversations c SET status='CLOSED',updated_at=GREATEST(c.updated_at,statement_timestamp())
              WHERE c.id=ANY(%s) AND c.status='WAITING_AGENT' AND c.assigned_staff_id IS NULL
                AND EXISTS (SELECT 1 FROM public.customer_sessions s WHERE s.id=c.customer_session_id AND s.customer_id IS NULL)
              RETURNING c.id)
            SELECT count(*) FROM changed;
            """ % selected_ids)
        report['updated'] = int(updated[0])
        if report['updated'] != len(rows): raise RuntimeError('Eligibility changed, rolling back')
        report['afterInTransaction'] = json.loads(sql(STATS)[0])
        sql('COMMIT;')
        report['committed'] = True
        report['after'] = json.loads(sql(STATS)[0])
        (folder/'report.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
        print(json.dumps(report,ensure_ascii=False,indent=2))
    finally:
        if process.poll() is None:
            try:
                process.stdin.write('ROLLBACK;\n\\q\n')
                process.stdin.flush()
                process.communicate(timeout=10)
            except OSError:
                process.wait(timeout=10)
        if not report['committed']:
            (folder/'report.json').write_text(json.dumps(report,indent=2),encoding='utf-8')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apply',action='store_true',help='Perform the explicitly authorized local soft closure')
    run(parser.parse_args().apply)
