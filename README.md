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
