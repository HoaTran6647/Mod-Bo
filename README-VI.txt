MIMI CHAT ADDON - MÃ NGUỒN
Dành cho Minecraft Java 1.21.1, Fabric, Java 21.

Chức năng hiện tại:
- Khi gõ tên đúng của companion Pawbound rồi thêm lời nhắn, mod tìm Borya có tên đó trong phạm vi 24 block.
- Tin nhắn được xử lý cục bộ và không gửi lên máy chủ.
- Mimi trả lời bằng các câu thoại tiếng Việt định sẵn theo từ khóa.
- Ví dụ: "Mimi ơi", "Mimi khỏe không?", "Mimi đang làm gì?", "Mimi đi theo mình nhé".

BIÊN DỊCH THÀNH JAR:
1. Cần máy tính có Java 21 và Gradle 8.10.2 hoặc tương thích.
2. Mở terminal tại thư mục dự án và chạy: gradle build
3. File JAR nếu build thành công nằm trong build/libs/.

LƯU Ý QUAN TRỌNG:
Đây là mã nguồn, chưa phải JAR cài được. Trong môi trường tạo file hiện tại không có Gradle và không có kết nối mạng để tải Gradle/Fabric Loom, nên chưa thể biên dịch hoặc kiểm thử. Bản này dựa trên class BoryaEntity và metadata của Pawbound/McFriend bạn cung cấp; cần build và thử trong game trước khi xác nhận tương thích.

CÀI ĐẶT SAU KHI CÓ JAR:
Chép mimi-chat-addon-1.0.1.jar vào .minecraft/mods/ cùng Fabric API, McFriend và Pawbound. Không xóa hai mod gốc.
