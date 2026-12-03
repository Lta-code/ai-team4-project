"""Local audit collector. Evidence contains QA text and public IDs, never credentials."""
import argparse
import json
import sys
import time
from pathlib import Path
from urllib.request import ProxyHandler, Request, build_opener

sys.path.insert(0, str(Path(__file__).parent))
from customer_auth_qa import Client


def collect(base, ml, inputs, output):
    rows = []
    http = build_opener(ProxyHandler({}))
    for case in json.loads(inputs.read_text(encoding="utf-8")):
        row = dict(case)
        started = time.monotonic()
        try:
            req = Request(ml + "/v1/analyze", json.dumps({"text": case["input"]}).encode(),
                          {"Content-Type": "application/json"})
            with http.open(req, timeout=15) as response:
                row["rawInference"] = json.load(response)
            client = Client(base)
            cid, auth = client.guest()
            row["conversationId"] = cid
            ack = client.send(cid, auth, case["input"])
            row["ack"] = ack
            page = None
            for _ in range(50):
                page = client.history(cid, auth)
                if any(m["senderType"] != "CUSTOMER" for m in page["messages"]):
                    break
                time.sleep(.2)
            row["history"] = page
            row["execution"] = "HTTP_REAL" if len(page["messages"]) > 1 else "TIMEOUT_WAITING_REPLY"
        except Exception as error:
            row["execution"] = "ERROR"
            row["errorType"] = type(error).__name__
        row["elapsedSeconds"] = round(time.monotonic() - started, 3)
        rows.append(row)
        output.write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding="utf-8")
        print(case["id"], row["execution"], flush=True)


def contexts(base, output):
    scripts = {
        "TC80": ["Tôi muốn mua áo thun", "Dưới 300k thôi", "Màu trắng nhé", "Size M còn không?"],
        "TC81": ["Tìm áo thun dưới 300k", "Thôi, chuyển sang áo sơ mi", "Ngân sách tối đa 500k"],
        "TC82": ["Tôi muốn tư vấn size áo thun", "Tôi cao 170cm", "Tôi nặng 65kg"],
        "TC83": ["Cho tôi thông tin FP-001", "Áo này có màu trắng không?", "Giá bao nhiêu?"],
    }
    results = []
    for case, texts in scripts.items():
        client = Client(base)
        cid, auth = client.guest()
        turns = []
        for text in texts:
            ack = client.send(cid, auth, text)
            for _ in range(50):
                history = client.history(cid, auth)
                replies = [m for m in history["messages"] if int(m["sequenceNo"]) > int(ack["sequenceNo"])]
                if replies or history["status"] == "AGENT_ACTIVE":
                    break
                time.sleep(.2)
            turns.append({"input": text, "history": history})
        results.append({"id": case, "conversationId": cid, "turns": turns})
        output.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        print(case, "EXECUTED", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:8081")
    parser.add_argument("--ml-url", default="http://127.0.0.1:8000")
    parser.add_argument("--inputs", type=Path)
    parser.add_argument("--contexts", action="store_true")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    from urllib.parse import urlsplit
    for origin in (args.base_url, args.ml_url):
        endpoint = urlsplit(origin)
        if endpoint.scheme != "http" or endpoint.hostname not in {"127.0.0.1", "localhost"}:
            parser.error("Only localhost QA is supported")
    if args.contexts:
        contexts(args.base_url, args.output)
    elif args.inputs:
        collect(args.base_url, args.ml_url, args.inputs, args.output)
    else:
        parser.error("Supply --inputs or --contexts")
