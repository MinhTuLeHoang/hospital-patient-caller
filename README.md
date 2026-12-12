# hospital-patient-caller

Android app hỗ trợ gọi tên bệnh nhân tại bệnh viện / phòng khám.

## Ý tưởng chính

- **Mục tiêu:** Tự động hóa và chuẩn hóa việc gọi tên bệnh nhân theo số thứ tự / phòng khám / quầy tiếp nhận, giúp giảm nhầm lẫn và quá tải cho nhân viên y tế.
- **Tính năng dự kiến:**
  - Nhập hoặc đồng bộ danh sách bệnh nhân chờ (tên, số thứ tự, phòng/quầy).
  - Gọi tên bằng giọng nói (Text-to-Speech tiếng Việt) qua loa ngoài hoặc thiết bị hiển thị.
  - Quản lý trạng thái: *Đang chờ*, *Đang gọi*, *Đã vào khám*, *Vắng mặt / Gọi lại*.
  - Tùy chỉnh mẫu câu gọi (ví dụ: *"Mời bệnh nhân Nguyễn Văn A, số thứ tự 12, vào phòng khám số 3"*), tốc độ đọc và âm lượng.
  - Hỗ trợ hiển thị màn hình chờ (TV/tablet) nếu cần mở rộng sau.

## Tech Stack

- *Chưa quyết định (TBD)* — sẽ chọn giữa Native Android (Kotlin), Flutter hoặc React Native.
