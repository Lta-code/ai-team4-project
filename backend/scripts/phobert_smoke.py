"""Real HTTP demo smoke: adds labeled Guest sessions/messages; never deletes data or prints credentials."""
import argparse
import json
import re
import time
import uuid
from pathlib import Path
from urllib.request import Request, urlopen


def run(base, output, ai_down=False):
    def request(path, body=None, token=None):
        headers = {"Content-Type": "application/json", "X-Request-ID": str(uuid.uuid4())}
        if token:
            headers["Authorization"] = "Guest " + token
        data = None if body is None else json.dumps(body).encode()
        with urlopen(Request(base + path, data, headers), timeout=15) as response:
            return response.status, json.load(response)

    _, catalog = request("/api/v1/products?page=0&pageSize=100")
    products = {p["sku"]: p for p in catalog["products"]}
    cases = [
        ("greeting", "Xin chào shop", "BOT_ACTIVE", "Xin chào"),
        ("recommendation", "Tìm áo thun đen size L dưới 300k", "BOT_ACTIVE", "Sản phẩm phù hợp"),
        ("variant", "Áo thun nam Regular Logo màu đen size L còn hàng không?", "BOT_ACTIVE", "Tồn kho"),
        ("price", "Giá áo thun nam Regular Logo màu đen size L bao nhiêu?", "BOT_ACTIVE", "Giá ghi nhận"),
        ("fit", "Tìm áo thun cho người cao 175cm nặng 70kg", "BOT_ACTIVE", "Size phù hợp"),
        ("shipping", "Shop giao hàng bao lâu?", "BOT_ACTIVE", None),
        ("returns", "Shop có cho đổi trả không?", "BOT_ACTIVE", None),
        ("clarify", "asdfgh qwerty", "BOT_ACTIVE", "cung cấp thêm thông tin"),
        ("human", "Tôi muốn gặp nhân viên", "WAITING_AGENT", None),
        ("complaint", "Tôi rất thất vọng và muốn khiếu nại", "WAITING_AGENT", None),
    ]
    if ai_down:
        cases = [("ai_failure", "Xin chào shop", "WAITING_AGENT", None)]
    results = []
    for name, text, expected_status, substring in cases:
        _, guest = request("/api/v1/guest-sessions", {})
        cid, token = guest["conversationId"], guest["sessionToken"]
        status, ack = request(f"/api/v1/conversations/{cid}/messages",
                              {"clientMessageId": str(uuid.uuid4()), "content": text}, token)
        assert status == 201, (name, status)
        for _ in range(24):
            _, history = request(f"/api/v1/conversations/{cid}/messages?afterSeq=0&pageSize=50", token=token)
            if len(history["messages"]) > 1 or history["status"] != "BOT_ACTIVE":
                break
            time.sleep(.5)
        bots = [m for m in history["messages"] if m["senderType"] == "BOT"]
        result = {"case": name, "conversationId": cid, "customerMessageId": ack["messageId"],
                  "status": history["status"], "bot": bots[0]["content"] if bots else None}
        results.append(result)
        # Persist only synthetic evidence, never the Guest token.
        output.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        assert history["status"] == expected_status, result
        if expected_status == "BOT_ACTIVE":
            assert len(bots) == 1, result
            assert bots[0]["repliedToMessageId"] == ack["messageId"], result
            if substring:
                assert substring.lower() in bots[0]["content"].lower(), result
        else:
            assert not bots, result
        if name == "recommendation":
            skus = re.findall(r"\((FP-\d{3})\)", result["bot"])
            assert skus, result
            for sku in skus:
                product = products[sku]
                assert product["category"] == "ao_thun" and float(product["price"]) <= 299999, product
                assert any(v["color"].lower() == "đen" and v["size"] == "L" and v["stock_quantity"] > 0
                           for v in product["attributes"]["source"]["variants"]), product
        if name == "price":
            assert f"Giá ghi nhận: {int(float(products['FP-001']['price']))} VND" in result["bot"], result
        print(name, "RUNTIME_PASS", cid)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:8080")
    parser.add_argument("--output", type=Path, default=Path("target/phobert-smoke.json"))
    parser.add_argument("--ai-down", action="store_true", help="Verify durable CUSTOMER + safe HANDOFF after you stop AI")
    args = parser.parse_args()
    if not re.fullmatch(r"http://(?:127\.0\.0\.1|localhost):\d{1,5}", args.base_url):
        parser.error("Only an explicit local demo origin is allowed")
    run(args.base_url, args.output, args.ai_down)
