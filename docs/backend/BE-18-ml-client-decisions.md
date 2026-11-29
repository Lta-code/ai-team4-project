# BE-18 — ML HTTP client

Baseline BE-17 `1e65f28ace543fe1433f5adadfd0f420142a9bd7`. Nguồn gồm [BE-01](BE-01-requirements-review.md), [BE-CR-01](BE-CR-01-change-record.md), [ML contract](ml-contract.md), SRS và roadmap BE-18. BE-CR-01 xác nhận hướng PhoBERT multi-task và thay thế hướng fastText `/predict`. Tài liệu training tại workspace chưa cung cấp HTTP service đang chạy.

## Contract và phê duyệt

Backend Owner duyệt nghiệm thu riêng client bằng mock theo draft ngày 29/11/2026. ML Owner vẫn cần xác nhận wire contract và bàn giao endpoint. **LIVE ML VERIFICATION: NOT RUN** do chưa có endpoint được xác nhận. Fixtures là dữ liệu tổng hợp.

| Trường | Hành vi |
| --- | --- |
| Request | `POST /v1/analyze`, Content-Type và Accept `application/json`, body UTF-8 chỉ có `text`. Giữ nguyên nội dung hợp lệ. Giới hạn local 4.000 Unicode scalar values tương thích Guest ingress. Từ chối blank, NUL và surrogate đơn lẻ. |
| intent | Một trong 11 nhãn PhoBERT, đúng hoa thường. `FALLBACK` là kết quả hợp lệ. Nhãn legacy-only là lỗi schema. |
| confidence | JSON number trong [0,1], đọc dạng BigDecimal trước bất kỳ quyết định nào. Confidence threshold thuộc task sau. |
| modelVersion | Chuỗi cụ thể nonblank, tối đa 40 Unicode scalar values theo draft và `model_versions.version VARCHAR(40)`. Từ chối alias `active`. |
| entities | Array bắt buộc, có thể rỗng. Chỉ `PRODUCT` và `COLOR`. Text phải là nguyên cụm đã xuất hiện trong input, giữ thứ tự và các mục lặp. |
| JSON bổ sung | Bỏ qua field bổ sung. Kiểm đúng kiểu của field đã biết, từ chối JSON trùng key, trailing token, dạng số NaN/Infinity và UTF-8 lỗi. |

Wire labels gồm `COMPLAINT`, `FALLBACK`, `GREETING`, `ORDER_STATUS`, `PAYMENT_INFO`, `PRODUCT_COMPARISON`, `PRODUCT_INFO`, `PRODUCT_RECOMMENDATION`, `PROMOTION`, `RETURN_REFUND`, `SHIPPING_INFO`. Enum wire nằm riêng, cùng với enum entity. Dùng [request/response mẫu](examples/ml/analyze-success.json) khi đối chiếu.

## Thiết kế và vận hành

JDK HttpClient dùng chung qua bean Spring, gọi đồng bộ qua `analyze(String)`. Future của response dùng deadline đến hết body, gồm thời gian chờ kết nối khi cần. So với Spring RestClient dùng JDK adapter, cách này quản lý deadline và phân loại được timeout khi server đã gửi headers nhưng chưa gửi xong body. Dùng cấu hình typed, direct connection, HTTP/1.1, redirect NEVER, TLS theo JDK. URL chỉ từ cấu hình server và path luôn cố định. Client không nhận URL, credential, cookie hay request ID qua request DTO.

Giới hạn body 64 KiB với cả Content-Length và chunked. HTTP ngoài 200 được phân loại từ headers. Chỉ đọc JSON UTF-8, với media type `application/json`. Lỗi chỉ chứa category và HTTP status khi có. DTO toString che nội dung. Keepalive và TCP connect behavior theo JDK. Tầng ứng dụng gọi một lượt, không retry HTTP 4xx/5xx/timeout. Để mặc định JDK cho non-idempotent method retries. [JDK 21 HttpClient](https://docs.oracle.com/en/java/javase/21/docs/api/java.net.http/java/net/http/HttpClient.html) · [JDK networking properties](https://docs.oracle.com/en/java/javase/21/core/java-networking.html)

| Nhóm | Failure kind |
| --- | --- |
| Trước network | INVALID_REQUEST, INVALID_CONFIGURATION |
| Transport | CONNECTION_FAILURE, CONNECTION_TIMEOUT, RESPONSE_TIMEOUT, INTERRUPTED |
| HTTP | HTTP_CLIENT_ERROR, HTTP_SERVER_ERROR, UNEXPECTED_HTTP_RESPONSE |
| JSON/prediction | MALFORMED_JSON, INVALID_PREDICTION |

Mặc định `ML_CONNECT_TIMEOUT=200ms` và `ML_READ_TIMEOUT=1200ms` là giá trị kỹ thuật cho demo dựa trên ứng viên ML-D06. Cấu hình thiếu origin giữ startup healthy. Giá trị sai fail fast. Chỉ cần khai báo origin đã xác nhận trong cấu hình server của profile tương ứng. Client độc lập với Guest REST, transaction gửi tin, repository, registry và decision engine.

## Kiểm chứng và AI Usage Log

Kiểm thử HTTP dùng JDK HttpServer trên loopback. Các fixture trong repository kiểm method/path/header, Unicode, nhãn wire, confidence, modelVersion, entity, lỗi HTTP, redirect, connection refusal, mất kết nối sau POST, timeout trước headers và giữa body, cap body và sanitation. Configuration test kiểm bind local/test, cấu hình thiếu/sai và startup với listener theo dõi kết nối. Timeout kết nối TCP thực tế chưa được dựng. Evidence ghi dưới thư mục ignored `backend/target/be18-final`.

- Hai lượt xác minh cuối bằng Maven 3.9.12 báo BUILD SUCCESS và exit 0. Lượt default chạy 204 Surefire, gồm 58 ca HTTP client và 18 ca cấu hình BE-18. Shared regression chạy 148 Failsafe và lặp 111 Surefire G3. Tổng 352 ca riêng biệt, 463 lượt thực thi, 0 failures, errors hoặc skipped. Lượt ban đầu đạt 203 Surefire trước test ngắt kết nối cuối cùng. Compiler dùng release 21 với Temurin JDK 25. Runtime JDK 21 chưa chạy trực tiếp.
- Backend Owner duyệt chạy regression rollback trên `ai_chatbot_test` bằng `ai_chatbot_test_app`. Lượt này gồm Guest session, Guest ownership, repository và integrity. Hai ca rollback counter BE-11 thiếu UPDATE counter theo ACL hiện tại. `CustomerMessageIT` và `MessageHistoryIT` cần disposable để chạy các ca commit. Các suite seed, migration và connection provisioning nằm ngoài lượt regression được chọn.
- Listener ML loopback không nhận kết nối nào trong lượt G3 regression dù đã cấu hình origin. Hậu kiểm xác nhận test cùng ACL, Flyway V1 và 10 bảng nghiệp vụ rỗng. Dev được kiểm bằng SELECT, giữ nguyên dữ liệu demo, ACL và Flyway history. V1/V2 và public Guest API giữ nguyên.

AI dùng prompt BE-18, phê duyệt mock từ Backend Owner, source đã bàn giao và AJBEF v1.0 để phân tích, triển khai, rà diff và chạy kiểm thử. Kết quả là self-review từ source và bằng chứng thực thi. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4)
