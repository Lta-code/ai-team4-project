"""Local real-HTTP business QA. Creates demo chat data, never deletes it or prints credentials."""
import argparse
import getpass
import json
import os
import re
import time
import uuid
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen


def run(base, output, live_chat=False, ai_down=False):
    results = []

    def record(id, expected, actual, passed=True):
        results.append({"id": id, "preconditions": base + "; real PostgreSQL, AI enabled", "expected": expected,
                        "actual": actual, "status": "PASS" if passed else "FAIL"})
        output.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        print(id, results[-1]["status"])
        assert passed, id

    def request(path, body=None, auth=None, expected=200):
        headers = {"Content-Type": "application/json", "X-Request-ID": str(uuid.uuid4())}
        if auth:
            headers["Authorization"] = auth
        req = Request(base + path, None if body is None else json.dumps(body).encode(), headers)
        try:
            with urlopen(req, timeout=15) as response:
                code, value = response.status, json.load(response)
        except HTTPError as error:
            code, value = error.code, json.load(error)
        assert code == expected, (path, code, value.get("code"))
        return value

    def guest():
        value = request("/api/v1/guest-sessions", {}, expected=201)
        return value["conversationId"], "Guest " + value["sessionToken"]

    def send(cid, auth, text, staff=False, key=None, expected=201):
        path = f"/api/v1/{'staff/' if staff else ''}conversations/{cid}/messages"
        return request(path, {"clientMessageId": key or str(uuid.uuid4()), "content": text}, auth, expected)

    def history(cid, auth, staff=False):
        return request(f"/api/v1/{'staff/' if staff else ''}conversations/{cid}/messages?afterSeq=0&pageSize=100", auth=auth)

    if live_chat:
        def login(role):
            email = os.getenv("QA_" + role + "_EMAIL") or input(role + " email: ")
            password = os.getenv("QA_" + role + "_PASSWORD") or getpass.getpass(role + " password: ")
            response = request("/api/v1/auth/login", {"email": email, "password": password})
            assert response["role"] == role
            return "Bearer " + response["accessToken"]
        staff, admin = login("STAFF"), login("ADMIN")
        cid, auth = guest()
        send(cid, auth, "Tôi muốn gặp nhân viên")
        for _ in range(30):
            page = history(cid, auth)
            if page["status"] == "WAITING_AGENT":
                break
            time.sleep(.2)
        record("LIVE-01", "WAITING_AGENT + visible SYSTEM notice", {"conversationId": cid, "history": page},
               page["status"] == "WAITING_AGENT" and any(m["senderType"] == "SYSTEM" for m in page["messages"]))
        request(f"/api/v1/conversations/{cid}/handoff", {}, auth, 202)
        page = history(cid, auth)
        record("LIVE-02", "Repeated handoff creates one SYSTEM notice", cid,
               sum(m["senderType"] == "SYSTEM" for m in page["messages"]) == 1)
        request(f"/api/v1/staff/conversations/{cid}/claim", {}, admin, 403)
        record("LIVE-03", "ADMIN Claim remains forbidden (BE-30)", {"http": 403, "conversationId": cid})
        request("/api/v1/staff/queue?page=0&pageSize=50", auth=staff)
        record("LIVE-04", "STAFF queue request valid", {"http": 200})
        request(f"/api/v1/staff/conversations/{cid}/messages?afterSeq=0&pageSize=50", auth=staff, expected=403)
        record("LIVE-05", "History inaccessible before assignment", {"http": 403})
        request(f"/api/v1/staff/conversations/{cid}/claim", {}, staff)
        record("LIVE-06", "STAFF Claim succeeds", {"http": 200, "conversationId": cid})
        staff_page = history(cid, staff, True)
        record("LIVE-07", "Assigned staff reads customer history", cid,
               any(m["content"] == "Tôi muốn gặp nhân viên" for m in staff_page["messages"]))
        send(cid, staff, "Nhân viên ATELIER 4 đã tiếp nhận kiểm thử.", True)
        page = history(cid, auth)
        record("LIVE-08", "Guest receives staff reply and AGENT_ACTIVE", {"conversationId": cid, "history": page},
               page["status"] == "AGENT_ACTIVE" and any(m["senderType"] == "STAFF" for m in page["messages"]))
        key = str(uuid.uuid4())
        first = send(cid, auth, "FP-001 giá bao nhiêu?", key=key)
        duplicate = send(cid, auth, "FP-001 giá bao nhiêu?", key=key, expected=200)
        time.sleep(3.5)
        page = history(cid, staff, True)
        record("LIVE-09", "Customer reply visible to staff, duplicate retry has same ID", cid,
               first["messageId"] == duplicate["messageId"] and sum(m["clientMessageId"] == key for m in page["messages"]) == 1)
        record("LIVE-10", "No BOT after STAFF Claim with AI enabled", {"conversationId": cid, "history": page},
               not any(m["senderType"] == "BOT" for m in page["messages"]))
        return

    cases = [("AI-001", "Tìm áo thun dưới 10k", "BOT_ACTIVE", ["chưa có", "tiêu chí"]),
             ("AI-002", "Áo thun FP-001 giá bao nhiêu?", "BOT_ACTIVE", ["FP-001", "249000"]),
             ("AI-003", "Tôi cao 170cm nặng 65kg, mặc áo thun size gì?", "BOT_ACTIVE", ["bảng size", "L"]),
             ("AI-004", "Shop giao hàng mất bao lâu?", "BOT_ACTIVE", ["2–4"]),
             ("AI-005", "Shop có cho đổi trả không?", "BOT_ACTIVE", ["7 ngày", "nguyên nhãn"]),
             ("AI-006", "Shop có bán tai nghe không?", "BOT_ACTIVE", ["thời trang"]),
             ("BASE-01", "Xin chào shop", "BOT_ACTIVE", ["ATELIER 4"]),
             ("BASE-02", "Tìm áo thun đen size L dưới 300k", "BOT_ACTIVE", ["FP-001", "đen / L"]),
             ("HANDOFF-01", "Tôi muốn gặp nhân viên", "WAITING_AGENT", ["chuyển", "nhân viên"]),
             ("HANDOFF-02", "Tôi muốn khiếu nại", "WAITING_AGENT", ["chuyển", "nhân viên"])]
    if ai_down:
        cases = [("AI-DOWN", "Xin chào shop", "WAITING_AGENT", ["tạm thời gián đoạn", "nhân viên"])]
    for id, text, state, terms in cases:
        cid, auth = guest()
        ack = send(cid, auth, text)
        for _ in range(30):
            page = history(cid, auth)
            if len(page["messages"]) > 1:
                break
            time.sleep(.3)
        replies = [m for m in page["messages"] if m["senderType"] != "CUSTOMER"]
        content = "\n".join(m["content"] for m in replies)
        record(id, {"input": text, "state": state, "terms": terms},
               {"conversationId": cid, "customerMessageId": ack["messageId"], "history": page},
               page["status"] == state and len(replies) == 1 and all(term in content for term in terms))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://127.0.0.1:8081")
    parser.add_argument("--output", type=Path, default=Path("target/business-e2e.json"))
    parser.add_argument("--live-chat", action="store_true")
    parser.add_argument("--ai-down", action="store_true")
    args = parser.parse_args()
    if not re.fullmatch(r"http://(?:127\.0\.0\.1|localhost):\d{1,5}", args.base_url):
        parser.error("Only local demo origins are supported")
    run(args.base_url, args.output, args.live_chat, args.ai_down)
