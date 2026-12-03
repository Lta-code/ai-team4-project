"""Freeze read-only PostgreSQL product oracle and FP.1/2 inputs BEFORE implementation tuning."""
import ast
import hashlib
import json
import os
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'backend/target/fp12'


def freeze():
    OUT.mkdir(parents=True, exist_ok=True)
    destination = OUT / 'frozen.json'
    if destination.exists():
        raise SystemExit('Oracle already frozen; refusing to overwrite')
    sql = """BEGIN READ ONLY; SELECT json_agg(row_to_json(p) ORDER BY sku) FROM
      (SELECT sku,name,category,price,stock_qty,attributes_json FROM products
       WHERE sku LIKE 'FP-%' AND is_active IS TRUE) p; COMMIT;"""
    run = subprocess.run([r'C:\Program Files\PostgreSQL\17\bin\psql.exe', '-X', '-w', '-qAt',
        '-v', 'ON_ERROR_STOP=1', '-h', '127.0.0.1', '-U', 'ai_chatbot_app', '-d', 'ai_chatbot_dev'],
        input=sql, text=True, encoding='utf-8', capture_output=True, check=True,
        env=dict(os.environ, PGPASSWORD=os.environ['DB_PASSWORD'], PGCLIENTENCODING='UTF8'))
    products = json.loads(run.stdout)
    assert len(products) == 30
    cases = []
    def add(kind, sku, question, **expected):
        cases.append(dict(id=f'{kind}-{sku}-{len(cases):03}', group=kind, input=question,
                          expected=dict(sku=sku, **expected)))
    for p in products:
        sku, a = p['sku'], p['attributes_json']
        variants = a['fashion']['variants']
        assert len(variants) == 6
        assert len({(v['color'], v['size']) for v in variants}) == len(variants)
        total = sum(v['stock_qty'] for v in variants)
        source = a['source']['product']
        add('IDENTITY', sku, f'Thông tin sản phẩm {sku}', decision='AUTO_REPLY')
        add('LEGACY', sku, f'Giá {source["product_id"]} bao nhiêu?', price=p['price'], decision='AUTO_REPLY')
        add('ASK', sku, f'Cho mình hỏi {p["name"]} ({sku}) có những size gì, màu gì và còn hàng không?',
            total=total, colors=a['fashion']['colors'], sizes=[s['code'] for s in a['fashion']['sizes']], decision='AUTO_REPLY')
        add('PRICE', sku, f'Giá {sku} bao nhiêu?', price=p['price'], decision='AUTO_REPLY')
        add('TOTAL', sku, f'{sku} còn bao nhiêu sản phẩm?', stock=total, decision='AUTO_REPLY')
        add('MATERIAL', sku, f'{sku} làm bằng chất liệu gì?', contains=a.get('material', source.get('material')), decision='AUTO_REPLY')
        add('DESCRIPTION', sku, f'Mô tả sản phẩm {sku}', contains=a.get('description', source.get('description')), decision='AUTO_REPLY')
        add('DETAIL', sku, f'Tên, mã sản phẩm, danh mục, giá, chất liệu và mô tả của {sku} là gì?',
            contains=a.get('material', source.get('material')), description=a.get('description', source.get('description')),
            name=p['name'], category=p['category'], price=p['price'], decision='AUTO_REPLY')
        first = next((v for v in variants if v['stock_qty'] > 0), variants[0])
        add('MODAL', sku, f'{sku} màu {first["color"]} size {first["size"]} còn bao nhiêu?', stock=first['stock_qty'], decision='AUTO_REPLY')
        for v in variants:
            add('VARIANT', sku, f'{sku} màu {v["color"]} size {v["size"]} còn bao nhiêu?', stock=v['stock_qty'], decision='AUTO_REPLY')
        for color in a['fashion']['colors']:
            add('COLOR', sku, f'{sku} màu {color} còn bao nhiêu?', stock=sum(v['stock_qty'] for v in variants if v['color'] == color), decision='AUTO_REPLY')
        for size in a['fashion']['sizes']:
            add('SIZE', sku, f'{sku} size {size["code"]} còn bao nhiêu?', stock=sum(v['stock_qty'] for v in variants if v['size'] == size['code']), decision='AUTO_REPLY')
    # Independently worded inputs; freeze now, never relabel these as held out after tuning.
    paraphrases = [('Tổng cộng FP-001 đang còn bao nhiêu chiếc vậy shop?', 'FP-001', 80),
                   ('Cho biết chất liệu của FP-012 nhé', 'FP-012', None),
                   ('Mình muốn xem mô tả FP-021', 'FP-021', None),
                   ('Tồn kho size L của FP-008 là bao nhiêu?', 'FP-008', None),
                   ('Có bao nhiêu FP-030 màu đen?', 'FP-030', 0)]
    for q, sku, stock in paraphrases:
        add('PARAPHRASE', sku, q, stock=stock, decision='AUTO_REPLY')
    # Preserve the 46 prior oracle predicates without executing the report generator.
    tree = ast.parse((ROOT / 'backend/scripts/ai_1_report.py').read_text(encoding='utf-8'))
    specs = next(ast.literal_eval(n.value) for n in ast.walk(tree) if isinstance(n, ast.Assign)
                 and any(isinstance(t, ast.Name) and t.id == 'specs' for t in n.targets))
    assert len(specs) == 46
    frozen = dict(products=products, cases=cases, filterSpecs=specs,
                  policy='Frozen before FP.1/2 production edits. PostgreSQL read-only; no mock oracle.')
    content = json.dumps(frozen, ensure_ascii=False, indent=2)
    destination.write_text(content, encoding='utf-8')
    print(json.dumps(dict(products=len(products), cases=len(cases), filters=len(specs), sha256=hashlib.sha256(content.encode()).hexdigest())))


if __name__ == '__main__':
    freeze()
