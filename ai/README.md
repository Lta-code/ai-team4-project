# AI Service cho chatbot bán quần áo

AI Service nhận tin nhắn tiếng Việt, dùng PhoBERT để nhận diện ý định, sản phẩm và màu sắc, rồi lấy size, số đo, giá và mã đơn bằng quy tắc. Backend dùng kết quả này để tra cứu dữ liệu và soạn câu trả lời.

## Chạy trên Windows

1. Mở PowerShell trong thư mục `ai/`. Nếu chưa có môi trường Python 3.11 cho dự án, tạo bằng lệnh sau.

   ```powershell
   py -3.11 -m venv .venv
   ```

2. Cài các thư viện chạy service.

   ```powershell
   .\.venv\Scripts\python.exe -m pip install -r requirements.txt
   ```

3. Lấy file `phobert_intent_ner_8epoch.zip` [https://github.com/Lta-code/ai-team4-project/releases/download/ai-v1.0/phobert_intent_ner_8epoch.zip] và giải nén vào `ai/artifacts/phobert_intent_ner_8epoch/`. Đặt `joint_model.pt`, `config.json` và các file tokenizer trực tiếp trong thư mục này.

4. Khởi động API và giữ terminal mở.

   ```powershell
   .\.venv\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8000
   ```

Service nạp checkpoint và chạy warmup trước khi nhận request; chờ `Application startup complete`. Môi trường hiện có không cần cài lại dependency hoặc tải lại model. Cấu hình Backend và migration V2: [PhoBERT demo](../docs/backend/phobert-demo.md).

## Gọi API

| Mục | Giá trị |
| --- | --- |
| Phương thức và đường dẫn | `POST /v1/analyze` |
| Địa chỉ trên cùng máy | `http://127.0.0.1:8000/v1/analyze` |
| Content-Type | `application/json` |
| Body | `{"text": "Tìm áo thun đen size L dưới 300k"}` |

Để thử trên trình duyệt, mở [Swagger UI](http://127.0.0.1:8000/docs), chọn **POST /v1/analyze** → **Try it out**, nhập body trong bảng rồi bấm **Execute**. Xem JSON ở mục **Response body**.

Nếu Backend và AI Service chạy trên hai máy khác nhau, Backend dùng địa chỉ nơi AI Service được triển khai. `127.0.0.1` trỏ về chính máy đang gọi.

### JSON phản hồi minh họa

```json
{
  "intent": "PRODUCT_RECOMMENDATION",
  "confidence": 0.96,
  "modelVersion": "phobert-joint-v1",
  "entities": [
    {"type": "PRODUCT", "text": "áo thun"},
    {"type": "COLOR", "text": "đen"}
  ],
  "filters": {
    "size": "L",
    "height_cm": null,
    "weight_kg": null,
    "price_min": null,
    "price_max": 299999,
    "order_code": null
  }
}
```

- `confidence` là điểm softmax của intent được chọn. Giá trị trên chỉ để minh họa định dạng.
- `entities` là mảng rỗng khi mô hình không nhận diện sản phẩm hoặc màu sắc.
- `filters` dùng `null` khi chưa xác định được điều kiện lọc. Giá tính theo đồng Việt Nam, cả hai cận đều bao gồm. Ví dụ “dưới 300k” cho `price_max = 299999`.
- Backend demo dùng Java SlotExtractor làm nguồn điều kiện duy nhất từ tin nhắn gốc; `filters` Python chỉ là thông tin bổ trợ, không ghi đè bộ lọc Java. Mã đơn demo vẫn tra bằng Mock Order; intent ORDER_STATUS chuyển nhân viên, không có Backend đơn hàng.

Mẫu request và response nằm trong [analyze_example.json](analyze_example.json).

### Lỗi thường gặp

| Kết quả | Cách kiểm tra |
| --- | --- |
| `No module named uvicorn` | Cài thư viện vào đúng `.venv` bằng lệnh ở bước 2. |
| Trình duyệt báo từ chối kết nối | Kiểm tra terminal đã hiện `Uvicorn running on http://127.0.0.1:8000` và vẫn đang chạy. |
| HTTP `422` | Kiểm tra body có trường `text` là chuỗi có nội dung. |
| HTTP `503` | Kiểm tra checkpoint đã được giải nén đúng vị trí ở bước 3. |

## File dùng khi huấn luyện lại

Notebook huấn luyện và `data/train.json`, `data/val.json`, `data/test.json` phục vụ huấn luyện và đánh giá. Khi phục vụ dự đoán, `predict.py` nạp checkpoint đã xuất trong `artifacts/`.
