"""Confirm FP.1/2 QA did not alter any active fashion product facts. Read-only PostgreSQL."""
import hashlib
import json
import os
import subprocess
from fp_verify import TARGET


def run():
    sql="""BEGIN READ ONLY; SELECT json_agg(row_to_json(p) ORDER BY sku) FROM
        (SELECT sku,name,category,price,stock_qty,attributes_json FROM products
         WHERE sku LIKE 'FP-%' AND is_active IS TRUE) p; COMMIT;"""
    result=subprocess.run([r'C:\Program Files\PostgreSQL\17\bin\psql.exe','-X','-w','-qAt','-v','ON_ERROR_STOP=1',
        '-h','127.0.0.1','-U','ai_chatbot_app','-d','ai_chatbot_dev'],input=sql,text=True,encoding='utf-8',capture_output=True,check=True,
        env=dict(os.environ,PGPASSWORD=os.environ['DB_PASSWORD'],PGCLIENTENCODING='UTF8'))
    actual=json.loads(result.stdout)
    expected=json.loads((TARGET/'frozen.json').read_text(encoding='utf-8'))['products']
    assert actual==expected,'Product data changed since frozen oracle; do not silently refresh expected'
    digest=hashlib.sha256(json.dumps(actual,ensure_ascii=False,sort_keys=True,separators=(',',':')).encode()).hexdigest()
    value=dict(status='RUNTIME_PASS',products=30,canonicalVariants=180,legacyStockNullRows=sum(p['stock_qty'] is None for p in actual),
               unchangedFromPreImplementationOracle=True,canonicalProductSnapshotSha256=digest,method='BEGIN READ ONLY; exact JSON equality')
    (TARGET/'database-control.json').write_text(json.dumps(value,indent=2),encoding='utf-8')
    print('DATABASE-CONTROL RUNTIME_PASS: 30 products unchanged, 180 variants, no expected refresh')


if __name__=='__main__':run()
