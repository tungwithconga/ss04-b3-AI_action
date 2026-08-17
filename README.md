# Bài 3 — Tối ưu & Refactor mã nguồn ETL phòng thủ

## Mục tiêu

Refactor `IncidentETLService` để xử lý an toàn output từ LLM trước khi ghi xuống Database.

Luồng:

```text
Raw message
   ↓
ChatModel
   ↓
Raw AI response
   ↓
Sanitize markdown
   ↓
BeanOutputConverter
   ↓
IncidentExtraction
   ↓
Defensive Validation
   ↓
Map to Entity
   ↓
@Transactional
   ↓
Repository.save()
```

## Các cải tiến chính

### 1. Làm sạch markdown trước khi parse

LLM có thể trả:

```text
```json
{ ... }
```
```

`AiResponseSanitizer` sử dụng regex để bỏ code fence:

```java
private static final Pattern MARKDOWN_JSON_BLOCK = Pattern.compile(
    "(?is)^\\s*```(?:json)?\\s*(.*?)\\s*```\\s*$"
);
```

Chỉ JSON sạch mới được đưa vào `BeanOutputConverter`.

### 2. Defensive Validation trước Entity

DTO được kiểm tra thủ công:

- `orderCode` không được null/blank.
- `licensePlate` được normalize và phải khớp regex.
- `incidentType` không được rỗng.
- `urgency` chỉ nhận `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`.

Nếu vi phạm, ném `IncidentValidationException` trước khi gọi Repository.

### 3. Transaction

```java
@Transactional
public IncidentReport processReport(String rawMessage)
```

Nếu validation, mapping hoặc persistence ném RuntimeException, transaction sẽ rollback và không để trạng thái ghi dở dang.

### 4. Logging SLF4J

Service log các mốc:

- nhận raw message,
- AI parse thành công,
- persist thành công,
- lỗi đầy đủ kèm context và stack trace.

Raw message được rút gọn trước khi ghi log để tránh log quá dài.

## Tại sao JSON Schema / Format Instructions vẫn chưa đủ?

`BeanOutputConverter.getFormatInstructions()` và JSON Schema giúp mô hình hiểu **hình dạng dữ liệu mong muốn**, nhưng không biến output của LLM thành dữ liệu đáng tin tuyệt đối.

Có 5 lý do bắt buộc phải Defensive Validation:

1. **LLM không phải parser xác định.**  
   Model có thể vi phạm format, thêm markdown hoặc trả JSON không hoàn chỉnh.

2. **Schema chủ yếu kiểm soát cấu trúc, không bảo đảm nghiệp vụ.**  
   Một chuỗi `"ABC"` vẫn là JSON string hợp lệ nhưng có thể không phải biển số hợp lệ.

3. **Null vẫn có thể xuất hiện.**  
   Model có thể bỏ trường hoặc trả `null`, trong khi database có `NOT NULL`.

4. **Enum nghiệp vụ cần whitelist.**  
   Model có thể trả `"URGENT"` hoặc `"VERY_HIGH"` dù ứng dụng chỉ hỗ trợ 4 mức.

5. **Database constraint là lớp phòng thủ cuối, không nên là lớp đầu.**  
   Nếu chờ Hibernate/DB phát hiện lỗi thì lỗi xảy ra muộn hơn, khó debug hơn và thông báo nghiệp vụ kém rõ ràng.

Nguyên tắc nên áp dụng:

```text
AI Output = Untrusted Input
```

JSON Schema giúp giảm lỗi, còn Defensive Validation quyết định dữ liệu có được hệ thống chấp nhận hay không.

## Minh chứng luồng thành công

Khi AI trả JSON bọc markdown:

```text
```json
{
  "orderCode": "ORD-001",
  "licensePlate": "29H-12345",
  "incidentType": "VEHICLE_BREAKDOWN",
  "urgency": "HIGH"
}
```
```

Log kỳ vọng:

```text
INFO  IncidentETLService - Received incident message for ETL. rawMessage=Xe hỏng lốp, đơn ORD-001, biển 29H-12345
INFO  IncidentETLService - AI response parsed successfully. orderCode=ORD-001, licensePlate=29H-12345, urgency=HIGH
INFO  IncidentETLService - Incident persisted successfully. id=1, orderCode=ORD-001
```

## Minh chứng dữ liệu lỗi / rollback

Nếu AI trả:

```json
{
  "orderCode": null,
  "licensePlate": "29H-12345",
  "incidentType": "DELIVERY_DELAY",
  "urgency": "HIGH"
}
```

Log kỳ vọng:

```text
INFO  IncidentETLService - Received incident message for ETL. rawMessage=Đơn bị chậm, biển 29H-12345
INFO  IncidentETLService - AI response parsed successfully. orderCode=null, licensePlate=29H-12345, urgency=HIGH
ERROR IncidentETLService - Incident ETL failed. rawMessage=Đơn bị chậm, biển 29H-12345, errorType=IncidentValidationException, message=orderCode must not be blank
```

`repository.save()` không được gọi, vì validation fail trước persistence. Nếu lỗi xảy ra sau khi transaction đã bắt đầu thao tác DB thì RuntimeException sẽ làm transaction rollback.

## Chạy test

```bash
mvn clean test
```

## Chạy ứng dụng

```bash
mvn spring-boot:run
```

Project dùng H2 in-memory nên không cần cài database ngoài.
