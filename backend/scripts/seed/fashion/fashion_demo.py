"""Validate fashion data and seed isolated tests or the guarded local demo database."""
import argparse
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import re
import sys
import subprocess
import tempfile
import shutil
import unicodedata
from urllib.parse import urlsplit
from uuid import NAMESPACE_URL, uuid5

VERSION = "fashion-demo-v1.0.0"
CLASSIFICATION = "SYNTHETIC_DEMO_DATA"
SOURCE_SHA256 = "44079ebd47c63c16a7fa8bb8372d08d1669124b0453b62fefe0adbc9881a3192"
DATABASE = "ai_chatbot_fashion_data_it"
SEED_ROLE = DATABASE + "_seed"
CATEGORIES = {
    "Áo thun": "ao_thun", "Áo sơ mi": "ao_so_mi", "Áo polo": "ao_polo", "Áo khoác": "ao_khoac",
    "Quần jeans": "quan_jeans", "Quần kaki": "quan_kaki", "Quần short": "quan_short",
    "Váy": "vay", "Đồ thể thao": "do_the_thao", "Hoodie": "hoodie",
}
SIZES = ("XS", "S", "M", "L", "XL", "XXL")
GENDERS = {"Nam": (151, 42), "Nữ": (143, 36), "Unisex": (147, 40)}
CATEGORY_OFFSETS = {
    "Áo khoác": (1, 2), "Hoodie": (1, 1), "Quần jeans": (-1, 0), "Quần kaki": (-1, 0),
    "Quần short": (-1, 0), "Váy": (-1, -1), "Đồ thể thao": (1, 0),
}
FIT_OFFSETS = {"boxy": -2, "cropped": -1, "oversize": -3, "wide leg": -1, "baggy": -2, "bút chì": 1}
PRODUCT_FIELDS = frozenset((
    "product_id", "product_name", "category", "description", "material", "style", "gender_target",
    "season", "image_url", "specifications", "source_url", "source_brand", "data_note", "image_color",
    "image_source_url",
))
VARIANT_FIELDS = frozenset(("product_id", "sku", "color", "size", "price", "stock_quantity", "variant_image_url"))
INTENTS = {"PRODUCT_SEARCH", "PRODUCT_INFO", "SHIPPING_POLICY", "RETURN_POLICY", "HUMAN_SUPPORT", "OTHER"}
ACTIVE_FAQ_KEYS = {
    ("SHIPPING_POLICY", "SHIPPING_FEE"), ("SHIPPING_POLICY", "SHIPPING_TIME"),
    ("SHIPPING_POLICY", "SHIPPING_SCHEDULE"), ("RETURN_POLICY", "RETURN_CONDITIONS"),
    ("RETURN_POLICY", "INSPECT_ON_DELIVERY"), ("RETURN_POLICY", "EXCHANGE_WRONG_VARIANT"),
}
FICTIONAL = "Chính sách hư cấu của cửa hàng demo. "
GUIDELINE = "Hướng dẫn size tổng hợp cho demo, không phải bảng size của nhà bán."
FAQS = (
    ("PRODUCT_SEARCH", "FASHION_DAILY", "Chọn đồ mặc hằng ngày thế nào?",
     "Bạn có thể lọc theo danh mục, màu và ngân sách. Nêu mẫu cụ thể nếu cần kiểm size của mẫu đó."),
    ("PRODUCT_SEARCH", "FASHION_WORKWEAR", "Tư vấn phối đồ công sở?",
     "Bạn có thể tham khảo áo sơ mi và quần kaki trong catalog demo. Chọn phom và màu theo nhu cầu của bạn."),
    ("PRODUCT_SEARCH", "FASHION_BUDGET", "Có thể chọn đồ theo ngân sách không?",
     "Hãy nêu khoảng giá bằng VND. Mức giá trong catalog là giá tổng hợp phục vụ demo."),
    ("PRODUCT_INFO", "FASHION_BODY_MEASURES", "Cần thông tin gì để tư vấn size?",
     "Nêu tên hoặc mã sản phẩm, chiều cao (cm) và cân nặng (kg) để đối chiếu bảng size demo của đúng mẫu."),
    ("PRODUCT_INFO", "FASHION_SIZE_BOUNDARY", "Tôi nằm giữa hai size thì chọn sao?",
     "Nếu cả hai size khớp, hãy nêu thêm sở thích mặc gọn hay rộng hoặc nhờ nhân viên tư vấn."),
    ("PRODUCT_INFO", "FASHION_SIZE_DIFFERENCES", "Size M có giống nhau giữa các mẫu không?",
     "Cần tra bảng size của từng mẫu. Hướng dẫn trong catalog được tổng hợp cho demo."),
    ("PRODUCT_INFO", "FASHION_MISSING_SIZE", "Nếu không có size tôi cần thì sao?",
     "Chỉ các size có trong dữ liệu của mẫu được dùng để tư vấn. Bạn có thể yêu cầu hỗ trợ chọn mẫu khác."),
    ("PRODUCT_INFO", "FASHION_COLORS", "Làm sao kiểm tra mẫu có những màu nào?",
     "Hãy nêu tên hoặc mã sản phẩm. Màu trong catalog là màu của dữ liệu demo."),
    ("PRODUCT_INFO", "FASHION_EXACT_STOCK", "Màu đen size M còn hàng không?",
     "Hãy nêu đúng mẫu. Tồn ghi nhận được tra theo cùng một cặp màu và size của mẫu đó."),
    ("PRODUCT_INFO", "FASHION_UNKNOWN_STOCK", "Tồn chưa xác nhận có nghĩa gì?",
     "Dữ liệu demo chưa có số lượng cho cặp màu và size đó. Hãy hỏi nhân viên nếu cần xác nhận."),
    ("PRODUCT_INFO", "FASHION_ZERO_STOCK", "Số lượng tồn bằng 0 có nghĩa gì?",
     "Cặp màu và size đang được ghi nhận bằng 0 trong dữ liệu demo."),
    ("PRODUCT_INFO", "FASHION_MATERIAL", "Xem thông tin chất liệu ở đâu?",
     "Catalog lưu chất liệu tham chiếu theo từng mẫu. Với hàng thật hãy đối chiếu nhãn của sản phẩm."),
    ("PRODUCT_INFO", "FASHION_WASH", "Nên giặt quần áo lần đầu thế nào?",
     "Đọc nhãn thật trước khi giặt, phân loại màu và dùng chế độ phù hợp với chất liệu."),
    ("PRODUCT_INFO", "FASHION_DRY", "Cách phơi đồ để giữ phom?",
     "Xem hướng dẫn trên nhãn. Nếu nhãn cho phép, phơi thoáng và sắp xếp để đồ giữ đúng phom."),
    ("SHIPPING_POLICY", "SHIPPING_FEE", "Phí giao hàng được tính thế nào?",
     FICTIONAL + "Màn hình mô phỏng hiển thị phí theo vùng trước bước xác nhận."),
    ("SHIPPING_POLICY", "SHIPPING_TIME", "Giao hàng trong bao lâu?",
     FICTIONAL + "Thời gian minh họa là 2–4 ngày làm việc. Đây là thông tin mô phỏng, không phải cam kết giao hàng."),
    ("SHIPPING_POLICY", "SHIPPING_SCHEDULE", "Tôi có thể chọn giờ giao hàng không?",
     FICTIONAL + "Kịch bản này không đặt khung giờ giao cụ thể. Hãy hỏi nhân viên demo nếu cần trình diễn tình huống đó."),
    ("OTHER", "FASHION_PAYMENT_METHODS", "Demo minh họa phương thức thanh toán nào?",
     FICTIONAL + "Có thể minh họa lựa chọn thanh toán khi nhận hàng. Không phát sinh giao dịch thật."),
    ("OTHER", "FASHION_PAYMENT_CONFIRMATION", "Bot có xác nhận được tôi đã thanh toán không?",
     FICTIONAL + "Demo không xử lý hoặc xác nhận giao dịch cá nhân. Có thể yêu cầu gặp nhân viên hỗ trợ."),
    ("RETURN_POLICY", "RETURN_CONDITIONS", "Điều kiện đổi trả là gì?",
     FICTIONAL + "Kịch bản minh họa cho đổi trong 7 ngày nếu còn nhãn và chưa sử dụng. Nhân viên demo hỗ trợ phần còn lại."),
    ("RETURN_POLICY", "INSPECT_ON_DELIVERY", "Kiểm tra gì khi nhận hàng?",
     FICTIONAL + "Trong tình huống minh họa, kiểm tên mẫu, màu, size, nhãn và tình trạng gói."),
    ("RETURN_POLICY", "EXCHANGE_WRONG_VARIANT", "Nếu nhận nhầm màu thì làm gì?",
     FICTIONAL + "Đối chiếu đúng mẫu và cặp màu/size rồi yêu cầu nhân viên hỗ trợ tình huống minh họa."),
    ("HUMAN_SUPPORT", "FASHION_REQUEST_AGENT", "Tôi muốn gặp nhân viên tư vấn.",
     "Bạn có thể yêu cầu gặp nhân viên. Hãy nêu mẫu và câu hỏi cần hỗ trợ, tránh gửi thông tin nhạy cảm."),
    ("HUMAN_SUPPORT", "FASHION_FIT_ASSISTANCE", "Ai có thể hỗ trợ khi tôi chưa chắc về size?",
     "Bạn có thể yêu cầu nhân viên. Cung cấp mã mẫu và nhu cầu mặc để nhân viên hỗ trợ."),
)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def unique_pairs(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f"Duplicate JSON object key: {key}")
        result[key] = value
    return result


def reject_constant(token):
    raise ValueError(f"Invalid JSON number: {token}")


def decode(raw):
    return json.loads(raw.decode("utf-8-sig"), object_pairs_hook=unique_pairs, parse_constant=reject_constant)


def norm(value):
    return " ".join(unicodedata.normalize("NFC", value).lower().split())


def nonblank(value):
    return isinstance(value, str) and bool(value.strip()) and "\0" not in value


def https_url(value):
    if not nonblank(value):
        return False
    parts = urlsplit(value)
    return parts.scheme == "https" and parts.hostname is not None and parts.username is None and parts.password is None


def shape(row, fields, label):
    require(isinstance(row, dict) and set(row) == fields, f"{label}: unexpected/missing fields")


def valid_stock(value):
    return value is None or type(value) is int and 0 <= value <= 2_147_483_647


def valid_price(value):
    return type(value) is int and 0 <= value <= 9_999_999_999


def source_index(source):
    shape(source, {"products", "variants", "aliases"}, "Source")
    require(all(isinstance(source[key], list) for key in source), "Expected source arrays")
    require(tuple(len(source[key]) for key in ("products", "variants", "aliases")) == (30, 180, 60),
            "Source counts differ from v1.0.0: expected 30 / 180 / 60")
    products, variants, aliases = {}, defaultdict(list), defaultdict(list)
    names, skus, seen_pairs, seen_aliases = {}, set(), set(), set()
    for row in source["products"]:
        shape(row, PRODUCT_FIELDS, "Product")
        key = row["product_id"]
        require(isinstance(key, str) and re.fullmatch(r"P[0-9]{3}", key) and key not in products, "Bad/duplicate product ID")
        require(all(nonblank(row[field]) for field in PRODUCT_FIELDS - {"specifications"}), f"{key}: invalid text")
        require(len(row["product_name"]) <= 255 and row["category"] in CATEGORIES and row["gender_target"] in GENDERS,
                f"{key}: invalid name, category or gender")
        require(isinstance(row["specifications"], dict) and nonblank(row["specifications"].get("fit")),
                f"{key}: missing fit")
        require(all(https_url(row[field]) for field in ("image_url", "image_source_url", "source_url")),
                f"{key}: expected HTTPS provenance links")
        name = norm(row["product_name"])
        require(name not in names, f"{key}: ambiguous normalized product name")
        names[name] = key
        products[key] = row
    for row in source["variants"]:
        shape(row, VARIANT_FIELDS, "Variant")
        key, sku = row["product_id"], row["sku"]
        require(key in products and nonblank(sku) and len(sku) <= 80 and sku not in skus, "Bad/duplicate variant SKU or orphan")
        require(nonblank(row["color"]) and nonblank(row["size"]), f"{sku}: invalid color or size")
        color, size = norm(row["color"]), row["size"].strip().upper()
        require(len(color) <= 24 and all(part.isalpha() and part.islower() for part in color.split(" "))
                and size in SIZES, f"{sku}: unsupported color or size")
        require(valid_price(row["price"]) and valid_stock(row["stock_quantity"]), f"{sku}: invalid price or stock")
        require(row["variant_image_url"] is None or https_url(row["variant_image_url"]),
                f"{sku}: expected HTTPS image URL or null")
        pair = key, color, size
        require(pair not in seen_pairs, f"{sku}: duplicate normalized color-size combination")
        skus.add(sku)
        seen_pairs.add(pair)
        variants[key].append(row)
    for row in source["aliases"]:
        shape(row, {"product_id", "alias"}, "Alias")
        key = row["product_id"]
        require(key in products and nonblank(row["alias"]), "Invalid alias or orphan")
        alias = norm(row["alias"])
        require(alias not in seen_aliases and names.get(alias, key) == key, f"{key}: duplicate/ambiguous alias")
        seen_aliases.add(alias)
        aliases[key].append(row)
    require(set(products) == set(variants) == set(aliases), "Missing related records")
    require({p["category"] for p in products.values()} == set(CATEGORIES), "Category coverage changed")
    for key, rows in variants.items():
        require(len({v["price"] for v in rows}) == 1, f"{key}: variant prices cannot be represented as one product price")
    return products, variants, aliases


def sizing(product, variants):
    height, weight = GENDERS[product["gender_target"]]
    height_delta, weight_delta = CATEGORY_OFFSETS.get(product["category"], (0, 0))
    weight_delta += FIT_OFFSETS.get(norm(product["specifications"]["fit"]), 0)
    offered = {v["size"].strip().upper() for v in variants}
    chart = []
    for index, code in enumerate(SIZES):
        if code not in offered:
            continue
        cm = height + height_delta + 5 * index
        kg = weight + weight_delta + 6 * index
        chart.append({"code": code, "height_cm": {"min": cm, "max": cm + 5},
                      "weight_kg": {"min": kg, "max": kg + 6}})
    return {"classification": "SYNTHETIC_DEMO_GUIDELINE", "note": GUIDELINE, "sizes": chart}


def namespace_id(kind, key):
    return str(uuid5(NAMESPACE_URL, f"io.github.ltacode.aichatbot/fashion-demo/{kind}/{key}"))


def generated_faqs():
    return [{"id": namespace_id("faq", subtopic), "intent_code": intent, "subtopic": subtopic,
             "question": question, "answer_template": answer, "is_active": (intent, subtopic) in ACTIVE_FAQ_KEYS}
            for intent, subtopic, question, answer in FAQS]


def build(raw):
    source_sha256 = hashlib.sha256(raw).hexdigest()
    require(source_sha256 == SOURCE_SHA256, "Source file SHA-256 differs from the v1.0.0 input")
    source = decode(raw)
    products, variants, _ = source_index(source)
    return {
        "dataset_version": VERSION, "classification": CLASSIFICATION,
        "source_file": "products_clothing.json", "source_sha256": source_sha256,
        "source": source, "size_charts": {key: sizing(row, variants[key]) for key, row in products.items()},
        "faqs": generated_faqs(),
    }


def to_rows(dataset, source_bytes=None):
    shape(dataset, {"dataset_version", "classification", "source_file", "source_sha256",
                    "source", "size_charts", "faqs"}, "Dataset")
    require(dataset["dataset_version"] == VERSION and dataset["classification"] == CLASSIFICATION
            and dataset["source_file"] == "products_clothing.json"
            and dataset["source_sha256"] == SOURCE_SHA256,
            "Unexpected dataset identity")
    if source_bytes is not None:
        require(dataset["source"] == decode(source_bytes), "Dataset JSON content differs from supplied source")
    source = dataset["source"]
    products, variants, aliases = source_index(source)
    expected_charts = {key: sizing(row, variants[key]) for key, row in products.items()}
    require(dataset["size_charts"] == expected_charts, "Size charts differ from the generated guidelines")
    faqs = dataset["faqs"]
    require(faqs == generated_faqs() and 20 <= len(faqs) <= 30, "FAQ content or activation differs from v1.0.0")
    require(all(f["intent_code"] in INTENTS and len(f["subtopic"]) <= 80
                and nonblank(f["question"]) and nonblank(f["answer_template"]) for f in faqs), "Invalid FAQ mapping")
    require(len({(f["intent_code"], f["subtopic"]) for f in faqs}) == len(faqs), "Duplicate FAQ key")
    rows = []
    for key, product in products.items():
        offered = variants[key]
        chart = expected_charts[key]["sizes"]
        canonical = [{"color": norm(v["color"]), "size": v["size"].strip().upper(), "stock_qty": v["stock_quantity"]}
                     for v in offered]
        require({s["code"] for s in chart} == {v["size"] for v in canonical}
                and all(0 < s[unit]["min"] <= s[unit]["max"] for s in chart for unit in ("height_cm", "weight_kg")),
                f"{key}: invalid chart boundaries or missing size")
        rows.append({
            "id": namespace_id("product", key), "sku": "FP-" + key[1:], "name": product["product_name"],
            "category": CATEGORIES[product["category"]], "price": offered[0]["price"], "stock_qty": None,
            "is_active": True, "attributes_json": {
                "fashion": {"colors": sorted({v["color"] for v in canonical}), "sizes": chart, "variants": canonical},
                "demo": {"dataset_version": VERSION, "classification": CLASSIFICATION,
                         "size_chart_note": GUIDELINE, "source_sha256": dataset["source_sha256"]},
                "source": {"product": product, "variants": offered, "aliases": aliases[key]},
            },
        })
    return {"products": rows, "faqs": faqs}


SQL = r"""BEGIN ISOLATION LEVEL SERIALIZABLE;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

DO $seed$
DECLARE
    payload jsonb := $fashion_data$PAYLOAD$fashion_data$::jsonb;
    products_added integer;
    faqs_added integer;
BEGIN
    IF current_database() <> 'ai_chatbot_fashion_data_it'
        OR current_user::text <> 'ai_chatbot_fashion_data_it_seed'
        OR session_user <> current_user
        OR inet_server_addr() IS DISTINCT FROM '127.0.0.1'::inet
        OR inet_server_port() IS DISTINCT FROM 5432
    THEN
        RAISE EXCEPTION 'FASHION_DEMO_TARGET_MISMATCH';
    END IF;

    INSERT INTO public.products (id, sku, name, category, price, stock_qty, attributes_json, is_active)
    SELECT id, sku, name, category, price, stock_qty, attributes_json, is_active
    FROM jsonb_populate_recordset(NULL::public.products, payload->'products')
    ON CONFLICT DO NOTHING;
    GET DIAGNOSTICS products_added = ROW_COUNT;

    INSERT INTO public.faqs (id, intent_code, subtopic, question, answer_template, is_active)
    SELECT id, intent_code, subtopic, question, answer_template, is_active
    FROM jsonb_populate_recordset(NULL::public.faqs, payload->'faqs')
    ON CONFLICT DO NOTHING;
    GET DIAGNOSTICS faqs_added = ROW_COUNT;

    IF EXISTS (
        SELECT 1
        FROM jsonb_populate_recordset(NULL::public.products, payload->'products') AS src
        LEFT JOIN public.products AS db ON db.id = src.id
        WHERE ROW(db.id, db.sku, db.name, db.category, db.price, db.stock_qty, db.attributes_json, db.is_active)
            IS DISTINCT FROM
              ROW(src.id, src.sku, src.name, src.category, src.price, src.stock_qty, src.attributes_json, src.is_active)
    ) OR EXISTS (
        SELECT 1
        FROM jsonb_populate_recordset(NULL::public.faqs, payload->'faqs') AS src
        LEFT JOIN public.faqs AS db ON db.id = src.id
        WHERE ROW(db.id, db.intent_code, db.subtopic, db.question, db.answer_template, db.is_active)
            IS DISTINCT FROM
              ROW(src.id, src.intent_code, src.subtopic, src.question, src.answer_template, src.is_active)
    ) THEN
        RAISE EXCEPTION 'FASHION_DEMO_CONFLICT';
    END IF;
    RAISE NOTICE 'FASHION_DEMO_VERIFIED products_inserted=% faqs_inserted=%', products_added, faqs_added;
END;
$seed$;
COMMIT;
"""


def render_sql(dataset, local_demo=False, role="postgres"):
    rows = to_rows(dataset)
    sql = SQL
    if local_demo:
        require(re.fullmatch(r"[a-zA-Z_][a-zA-Z0-9_]{0,62}", role), "Invalid local seed role")
        rows["faqs"] = []  # Existing demo FAQs deliberately remain untouched.
        sql = sql.replace(DATABASE, "ai_chatbot_dev").replace("ai_chatbot_dev_seed", role)
        start = sql.index("    INSERT INTO public.faqs")
        end = sql.index("    IF EXISTS (", start)
        sql = sql[:start] + "    faqs_added := 0;\n\n" + sql[end:]
        start = sql.index("    ) OR EXISTS (")
        end = sql.index("    ) THEN", start)
        sql = sql[:start] + sql[end:]
    payload = json.dumps(rows, ensure_ascii=False, separators=(",", ":"), allow_nan=False)
    require("$fashion_data$" not in payload and "$seed$" not in payload, "SQL delimiter appears in the seed data")
    return "\\set ON_ERROR_STOP on\n\\encoding UTF8\n" + sql.replace("PAYLOAD", payload, 1)


def write_new(path, content):
    with path.open("x", encoding="utf-8", newline="\n") as file:
        file.write(content)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    build_command = commands.add_parser("build")
    build_command.add_argument("source", type=Path)
    build_command.add_argument("output", type=Path)
    check = commands.add_parser("verify")
    check.add_argument("dataset", type=Path)
    check.add_argument("--source", type=Path)
    sql = commands.add_parser("sql")
    sql.add_argument("dataset", type=Path)
    sql.add_argument("output", type=Path)
    sql.add_argument("--local-demo", action="store_true")
    sql.add_argument("--role", default="postgres")
    local = commands.add_parser("seed-local", help="Import products only into local ai_chatbot_dev; prompt for PostgreSQL password")
    local.add_argument("--role", default="postgres")
    local.add_argument("--psql", default=shutil.which("psql") or
                       ("C:/Program Files/PostgreSQL/17/bin/psql.exe"
                        if Path("C:/Program Files/PostgreSQL/17/bin/psql.exe").is_file() else "psql"))
    args = parser.parse_args()
    if args.command == "seed-local":
        data = decode(Path(__file__).with_name("fashion-demo-v1.0.0.json").read_bytes())
        with tempfile.TemporaryDirectory(prefix="fashion-demo-") as directory:
            path = Path(directory) / "seed.sql"
            write_new(path, render_sql(data, local_demo=True, role=args.role))
            raise SystemExit(subprocess.run([args.psql, "-X", "-W", "-h", "127.0.0.1", "-p", "5432",
                                            "-U", args.role, "-d", "ai_chatbot_dev", "-f", str(path)], check=False).returncode)
    if args.command == "build":
        data = build(args.source.read_bytes())
        to_rows(data)
        write_new(args.output, json.dumps(data, indent=2, ensure_ascii=False, allow_nan=False) + "\n")
    else:
        data = decode(args.dataset.read_bytes())
        if args.command == "sql":
            write_new(args.output, render_sql(data, local_demo=args.local_demo, role=args.role))
        else:
            rows = to_rows(data, args.source.read_bytes() if args.source else None)
            print(f"{VERSION}: {len(rows['products'])} products, {len(data['source']['variants'])} variants, "
                  f"{len(data['source']['aliases'])} aliases, {len(rows['faqs'])} FAQs. "
                  f"{sum(row['is_active'] for row in rows['faqs'])} matcher-ready FAQ rows")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, TypeError) as error:
        sys.exit(str(error))
