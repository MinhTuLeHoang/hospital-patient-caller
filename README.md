# hospital-patient-caller

Android app hỗ trợ gọi tên bệnh nhân tại bệnh viện / phòng khám.

## Giới thiệu & Tính năng hiện có

Ứng dụng biến điện thoại Android thành bộ gọi tên bệnh nhân chuyên dụng cho phòng khám / phòng siêu âm, phát qua loa Bluetooth hoặc loa máy với âm thanh rõ ràng, chống rè và lọc tạp âm phòng.

- **Gọi tên bệnh nhân (Hybrid & Full AI):**
  - Nhấn giữ (hoặc chạm bật/tắt) để đọc tên bệnh nhân; hỗ trợ kéo vào vùng **Hủy** để hủy tức thì hoặc **Lưu tên** để thu liên tiếp nhiều bệnh nhân trong 1 lần giữ (*xoay chiêu*).
  - Tự động ghép câu mẫu (`Xin mời bệnh nhân [Tên] đến [Phòng]`), hỗ trợ nhận diện giọng nói (Speech-to-Text tiếng Việt) kèm popup duyệt/sửa tên trước khi đọc bằng giọng AI.
  - Nhấn mạnh giọng đọc tên bệnh nhân (tăng độ lớn và đọc chậm hơn nhẹ ở chế độ AI; Soft-Knee Compressor cho giọng thu âm) để bệnh nhân nghe rõ.
- **Nói trực tiếp (Live Intercom):** Truyền giọng nói trực tiếp từ micro ra loa với bộ lọc ồn phần cứng/phần mềm và Limiter chống hú/vỡ tiếng.
- **Quản lý hàng đợi & Lịch sử gọi:**
  - Theo dõi trạng thái từng bệnh nhân (*Đang gọi*, *Đang chờ tới lượt*, *Đã vào*), tự động ngưng các lần lặp còn lại nếu bệnh nhân đã vào và chuyển sang người kế tiếp.
  - Nút **Gọi lại** phát 1 lần (tự khóa khi đang phát/chờ), vuốt để xóa, hoặc nhấn giữ >5 giây trên thẻ bệnh nhân để đóng gói `.zip` dữ liệu âm thanh phục vụ debug.
- **Chuyển phòng nhanh & Cấu hình chuyên sâu:**
  - Chuyển nhanh giữa các phòng siêu âm (`1`, `2`, `VIP` hoặc tự cấu hình) ngay trên màn hình chính.
  - Trang Cấu hình đầy đủ giải thích `?` cho từng tham số, **Phòng thử & Tinh chỉnh âm thanh (Audio Lab)** đa tầng kèm export `.zip`, Export/Import cấu hình JSON qua Clipboard, 4 theme pastel, giữ màn hình/chạy nền ổn định và tự kiểm tra/tải cập nhật APK từ GitHub Releases.

## Tech Stack

- **Nền tảng:** Android Native (Kotlin, `minSdk = 28`, `targetSdk = 35`, Java 17)
- **Giao diện (UI):** Jetpack Compose + Material 3 (`compose-bom:2024.11.00`) với 4 theme pastel (`Lavender Mist`, `Blush Petal`, `Warm Mocha`, `Editorial Slate`)
- **Âm thanh & DSP:**
  - `AudioRecord` / `AudioTrack` (24kHz 16-bit Mono PCM, Zero-Allocation `ShortArray` buffers)
  - Khử nhiễu phần cứng (`NoiseSuppressor`, `AcousticEchoCanceler`) & phần mềm (`High-Pass Filter` + `Adaptive Noise Gate`)
  - Chuẩn hóa âm lượng RMS, Time-Stretch (Overlap-Add giữ nguyên cao độ) và `DynamicsProcessing` Limiter
  - Định tuyến loa Bluetooth A2DP/BLE (`BluetoothRouter`) & dịch vụ chạy nền (`ForegroundService`)
- **Giọng nói (TTS & STT):** Android `TextToSpeech` (tiếng Việt) + Android `SpeechRecognizer` (stream PCM 16kHz qua `ParcelFileDescriptor` trên Android 13+)
- **Lưu trữ & Kiến trúc:** DataStore Preferences (`SettingsRepository`), Manual DI (`CallerApplication`), JSON Export/Import (`org.json`)
- **Build & CI/CD:** Gradle Kotlin DSL (R8 minify & shrink resources), GitHub Actions tự động build APK release & tạo GitHub Release
