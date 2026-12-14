package com.hospital.patientcaller.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

data class SettingHelpInfo(
    val title: String,
    val whatIsIt: String,
    val effectGuide: String,
    val defaultValue: String
)

/**
 * Slider chống chạm nhầm khi cuộn trang:
 * - Chạm vào phần thanh ngang (ngoài núm kéo) không làm nhảy giá trị.
 * - Chỉ khi chạm vào vùng núm kéo (thumb) và kéo ngang mới thay đổi giá trị;
 *   nếu vuốt dọc thì nhường hoàn toàn cho cuộn trang.
 */
@Composable
fun SafeThumbSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier
) {
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val currentValue by rememberUpdatedState(clamped)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val density = LocalDensity.current
    val thumbInsetPx = with(density) { 10.dp.toPx() }
    val thumbHitRadiusPx = with(density) { 24.dp.toPx() }

    Box(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = clamped,
            onValueChange = {},
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(valueRange) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val trackWidth = (size.width - 2f * thumbInsetPx).coerceAtLeast(1f)
                        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
                        val fraction = ((currentValue - valueRange.start) / span).coerceIn(0f, 1f)
                        val thumbCenterX = thumbInsetPx + fraction * trackWidth

                        // Chỉ nhận thao tác nếu điểm chạm nằm trong vùng núm kéo (thumb)
                        if (abs(down.position.x - thumbCenterX) > thumbHitRadiusPx) {
                            return@awaitEachGesture
                        }

                        var dragging = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            if (!dragging) {
                                val dx = abs(change.position.x - down.position.x)
                                val dy = abs(change.position.y - down.position.y)
                                if (dy > touchSlop && dy > dx) {
                                    // Người dùng đang vuốt dọc để cuộn trang -> nhả ra ngay
                                    return@awaitEachGesture
                                }
                                if (dx > touchSlop && dx >= dy) {
                                    dragging = true
                                }
                            }

                            if (dragging) {
                                change.consume()
                                val newFraction = ((change.position.x - thumbInsetPx) / trackWidth).coerceIn(0f, 1f)
                                val newVal = valueRange.start + newFraction * span
                                currentOnValueChange(newVal)
                            }
                        }
                    }
                }
        )
    }
}

/**
 * Nhãn cấu hình kèm nút `?`. Khi bấm vào `?` sẽ hiện hộp thoại giải thích trực quan:
 * - Nó là gì?
 * - Bật/Tăng thì sao, Tắt/Giảm thì sao?
 * - Mặc định đang là bao nhiêu?
 */
@Composable
fun SettingLabelWithHelp(
    text: String,
    help: SettingHelpInfo,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    var showHelp by remember { mutableStateOf(false) }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            color = palette.inkPrimary,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.width(2.dp))
        IconButton(
            onClick = { showHelp = true },
            modifier = Modifier.size(26.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                contentDescription = "Giải thích $text",
                tint = palette.primary.copy(alpha = 0.78f),
                modifier = Modifier.size(17.dp)
            )
        }
    }

    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            containerColor = palette.surface,
            title = {
                Text(
                    text = help.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = palette.inkPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Là gì?",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = palette.primary
                        )
                        Text(
                            text = help.whatIsIt,
                            fontSize = 13.sp,
                            color = palette.inkPrimary
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Ảnh hưởng khi chỉnh",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = palette.primary
                        )
                        Text(
                            text = help.effectGuide,
                            fontSize = 13.sp,
                            color = palette.inkSecondary
                        )
                    }
                    Surface(
                        color = palette.primarySoft,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Mặc định: ${help.defaultValue}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = palette.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHelp = false }) {
                    Text("Đã hiểu", fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

object SettingHelpCatalog {
    val prefixText = SettingHelpInfo(
        title = "Câu mở đầu (Prefix)",
        whatIsIt = "Đoạn chữ hệ thống tự đọc trước tên bệnh nhân.",
        effectGuide = "Để trống nếu chỉ muốn đọc tên bệnh nhân. Nên giữ ngắn gọn để bệnh nhân nghe rõ tên.",
        defaultValue = "\"Xin mời bệnh nhân\""
    )
    val suffixText = SettingHelpInfo(
        title = "Từ nối sau tên (Suffix)",
        whatIsIt = "Đoạn chữ hệ thống đọc ngay sau tên bệnh nhân, trước tên phòng siêu âm (ví dụ \"đến\").",
        effectGuide = "Kết hợp cùng Tên đọc của phòng đang chọn (vd: \"đến\" + \"phòng siêu âm số 1\"). Có thể để trống nếu muốn tự ghi trọn câu trong mục Phòng.",
        defaultValue = "\"đến\""
    )
    val roomPresets = SettingHelpInfo(
        title = "Danh sách phòng siêu âm",
        whatIsIt = "Danh sách các phòng để chuyển nhanh ngay trên Trang chủ bằng nút hình tròn.",
        effectGuide = "• Label: Chữ ngắn hiển thị trong nút tròn (vd: 1, 2, VIP).\n• Tên đọc (Value): Câu đầy đủ hệ thống sẽ phát ra loa (vd: \"phòng siêu âm số 1\").",
        defaultValue = "1 -> phòng siêu âm số 1 | 2 -> phòng siêu âm số 2 | VIP -> phòng siêu âm VIP"
    )
    val ttsSpeechRate = SettingHelpInfo(
        title = "Tốc độ đọc TTS (Giọng AI)",
        whatIsIt = "Tốc độ nói của giọng AI đọc câu mẫu hoặc đọc cả câu.",
        effectGuide = "• Tăng (> 1.0x): AI đọc nhanh hơn, gọi nhiều lượt nhanh.\n• Giảm (< 1.0x): AI đọc chậm, rõ chữ cho người lớn tuổi.",
        defaultValue = "0.95x"
    )
    val preferGoogleTts = SettingHelpInfo(
        title = "Ưu tiên giọng Google (TTS)",
        whatIsIt = "Tự động chọn bộ đọc Google (com.google.android.tts) thay vì bộ đọc mặc định của hãng (như Samsung TTS).",
        effectGuide = "• Bật: Đọc tiếng Việt chuẩn dấu, tránh lỗi máy Samsung đánh vần tên viết hoa như \"Ba\" thành \"B A\". Nếu máy không có Google TTS sẽ tự dùng engine mặc định.\n• Tắt: Dùng bộ đọc mặc định trong Cài đặt hệ thống.",
        defaultValue = "Bật"
    )
    val recordedVoiceSpeed = SettingHelpInfo(
        title = "Tốc độ giọng thu âm",
        whatIsIt = "Tăng hoặc giảm tốc độ phát lại giọng bạn tự thu mà vẫn giữ nguyên tông giọng (không bị giọng chipmunk).",
        effectGuide = "• Tăng (> 1.0x): Đọc tên nhanh hơn.\n• Giảm (< 1.0x): Đọc tên chậm rãi hơn.",
        defaultValue = "1.00x"
    )
    val ttsPitch = SettingHelpInfo(
        title = "Cao độ giọng TTS (Pitch)",
        whatIsIt = "Độ trầm hay thanh/bổng của giọng AI (KHÔNG phải âm lượng to/nhỏ).",
        effectGuide = "• Tăng (> 1.0): Giọng cao, thanh, bay bổng hơn.\n• Giảm (< 1.0): Giọng trầm, ấm, dày hơn.",
        defaultValue = "1.10"
    )
    val repeatCount = SettingHelpInfo(
        title = "Số lần lặp lại",
        whatIsIt = "Số lần loa phát lại trọn câu gọi cho mỗi lượt bệnh nhân.",
        effectGuide = "• Tăng: Đọc nhiều lần (2–5 lần) để bệnh nhân ở xa dễ nghe.\n• Giảm (1 lần): Chỉ đọc 1 lần duy nhất.",
        defaultValue = "2 lần"
    )
    val repeatIntervalMs = SettingHelpInfo(
        title = "Khoảng nghỉ giữa các lần lặp",
        whatIsIt = "Thời gian im lặng giữa lần đọc thứ nhất và lần đọc thứ hai (hoặc giữa các bệnh nhân trong hàng đợi).",
        effectGuide = "• Tăng: Nghỉ lâu hơn giữa 2 lần gọi.\n• Giảm: Đọc nối tiếp nhanh hơn.",
        defaultValue = "1500 ms (1.5 giây)"
    )
    val splicePaddingMs = SettingHelpInfo(
        title = "Khoảng nghỉ ghép nối (Padding)",
        whatIsIt = "Khoảng nghỉ ngắn chèn giữa câu AI mở đầu -> tên bạn thu -> câu AI kết thúc.",
        effectGuide = "• Tăng: Câu nghe tách bạch hơn giữa giọng AI và giọng thật.\n• Giảm (0 ms): Nối sát liên tục.",
        defaultValue = "80 ms"
    )
    val leadInSilenceMs = SettingHelpInfo(
        title = "Im lặng mở đầu Bluetooth (Lead-in)",
        whatIsIt = "Khoảng im lặng nhỏ phát trước khi đọc để loa Bluetooth kịp \"thức giấc\" (nhiều loa tiết kiệm pin hay mất 0.3s đầu).",
        effectGuide = "• Tăng: Tránh bị mất chữ \"Xin\" ở đầu câu trên loa Bluetooth.\n• Giảm (0 ms): Phát ngay lập tức (dùng khi phát loa máy hoặc loa không ngủ đông).",
        defaultValue = "400 ms"
    )
    val tailCaptureMs = SettingHelpInfo(
        title = "Thu thêm đuôi sau khi buông tay (Tail)",
        whatIsIt = "Sau khi bạn thả nút thu âm, micro vẫn thu thêm một chút để không bị cắt mất âm cuối của tên.",
        effectGuide = "• Tăng: An toàn không hụt chữ cuối nhưng phản hồi trễ hơn chút.\n• Giảm: Phản hồi nhanh ngay khi thả tay.",
        defaultValue = "280 ms"
    )
    val hardwareNs = SettingHelpInfo(
        title = "Khử nhiễu phần cứng (NoiseSuppressor)",
        whatIsIt = "Bộ lọc ồn tích hợp sẵn trong chip âm thanh của điện thoại khi mở micro.",
        effectGuide = "• Bật: Giảm tiếng ồn nền ngay từ phần cứng (áp dụng ở lần thu tiếp theo).\n• Tắt: Giữ nguyên tín hiệu mic thô (hữu ích nếu chip máy lọc quá gắt làm méo tiếng).",
        defaultValue = "Bật"
    )
    val echoCanceler = SettingHelpInfo(
        title = "Khử tiếng vọng (Echo Canceler)",
        whatIsIt = "Bộ triệt tiếng vọng khi âm thanh từ loa dội ngược vào micro (nhất là lúc dùng Nói trực tiếp).",
        effectGuide = "• Bật: Hạn chế hú rít và tiếng vang.\n• Tắt: Giữ nguyên âm thanh thu vào không can thiệp phần cứng.",
        defaultValue = "Bật"
    )
    val speechToText = SettingHelpInfo(
        title = "Nhận diện tên bệnh nhân (Speech-to-Text)",
        whatIsIt = "Tự động chuyển giọng nói bạn vừa thu thành chữ tiếng Việt để hiện tên bệnh nhân lên thẻ lịch sử.",
        effectGuide = "• Bật: Hiện tên rõ ràng thay vì \"Bệnh nhân #1\".\n• Tắt: Bỏ qua nhận diện chữ, phát nhanh theo file thu âm.",
        defaultValue = "Bật"
    )
    val aiFullRead = SettingHelpInfo(
        title = "Đọc toàn bộ bằng AI khi STT nhận diện được",
        whatIsIt = "Khi nhận diện được tên bệnh nhân thành chữ, hệ thống dùng giọng AI đọc trọn cả câu mượt mà thay vì ghép giọng thu âm.",
        effectGuide = "• Bật: Đồng bộ 1 giọng AI chuẩn, sạch tuyệt đối.\n• Tắt: Luôn giữ nguyên giọng thật của bạn để gọi tên.",
        defaultValue = "Bật"
    )
    val sttAutoApprove = SettingHelpInfo(
        title = "Thời gian chờ duyệt AI",
        whatIsIt = "Thời gian đếm ngược popup cho bạn kiểm tra/sửa lại tên AI nhận diện trước khi phát ra loa (tính từ lúc popup hiện lên).",
        effectGuide = "• Tăng (1–20 giây): Có nhiều thời gian sửa nếu AI nghe nhầm tên.\n• Giảm về 0: Phát ngay lập tức không hỏi lại.",
        defaultValue = "5 giây"
    )
    val noiseReductionLevel = SettingHelpInfo(
        title = "Mức độ khử nhiễu phần mềm (HPF + Noise Gate)",
        whatIsIt = "Bộ lọc âm thanh bằng phần mềm: cắt tiếng ù tần số thấp (quạt/điều hòa) và tự nén nhỏ tạp âm lúc bạn ngừng nói.",
        effectGuide = "• Tắt -> Nhẹ -> Vừa -> Mạnh: Càng cao lọc tiếng quạt càng sạch, nhưng nếu để Mạnh quá trong phòng yên tĩnh có thể làm nhỏ chữ đầu câu.",
        defaultValue = "Vừa (MEDIUM)"
    )
    val micGain = SettingHelpInfo(
        title = "Hệ số kích âm Micro (Gain)",
        whatIsIt = "Khuếch đại độ lớn âm thanh thu từ micro trước khi xử lý.",
        effectGuide = "• Tăng (> 2.5x): Giúp bắt được giọng nói nhỏ/xa micro. Cẩn thận: tăng quá cao sẽ gây vỡ tiếng (Clipping % > 0%).\n• Giảm (1.0x): Giữ nguyên âm lượng gốc.",
        defaultValue = "2.5x"
    )
    val voiceNormalization = SettingHelpInfo(
        title = "Cân bằng âm lượng giọng nói (RMS)",
        whatIsIt = "Tự động điều chỉnh âm lượng đoạn thu sao cho lúc nói to hay nói nhỏ thì tiếng phát ra loa vẫn đều nhau.",
        effectGuide = "• Bật: Âm lượng giữa các lượt gọi luôn đồng đều.\n• Tắt: Giữ nguyên độ to/nhỏ tự nhiên như lúc bạn thu.",
        defaultValue = "Bật"
    )
    val targetRmsDb = SettingHelpInfo(
        title = "Mức cân bằng âm lượng (Target RMS)",
        whatIsIt = "Độ lớn mục tiêu (tính bằng dBFS) mà tính năng Cân bằng giọng nói hướng tới. Số càng gần 0 thì càng to.",
        effectGuide = "• Tăng (vd -10 dBFS): Giọng phát ra to, lực hơn.\n• Giảm (vd -20 dBFS): Giọng phát ra nhỏ, dịu hơn.",
        defaultValue = "-15 dBFS"
    )
    val nameEmphasisDb = SettingHelpInfo(
        title = "Độ nhấn mạnh tên bệnh nhân",
        whatIsIt = "Độ chênh lệch âm lượng (dB) giúp đoạn đọc Tên bệnh nhân (cả giọng thu âm và giọng AI) nổi bật hơn câu mở đầu & kết thúc.",
        effectGuide = "• Tăng (+6 đến +10 dB): Tên bệnh nhân to vượt hẳn lên so với câu mẫu.\n• Giảm (0 dB): Tên và câu mẫu có độ lớn bằng nhau.",
        defaultValue = "+4.5 dB"
    )
    val limiterCeilingDb = SettingHelpInfo(
        title = "Trần chặn Limiter (Ceiling)",
        whatIsIt = "Mức trần âm lượng tối đa cho phép phát ra loa, giúp bảo vệ loa và tránh rè/chói tai.",
        effectGuide = "• Tăng (gần 0 dBFS): Cho phép đỉnh âm thanh lớn hơn.\n• Giảm (vd -6 dBFS): Chặn âm lượng sớm hơn, chống rè mạnh hơn.",
        defaultValue = "-5 dBFS"
    )
    val limiterAttackMs = SettingHelpInfo(
        title = "Limiter Attack",
        whatIsIt = "Tốc độ phản ứng của bộ chặn trần khi âm thanh đột ngột vượt quá mức Ceiling.",
        effectGuide = "• Giảm (1–5 ms): Chặn tức thì các tiếng nổ/hét đột ngột.\n• Tăng (> 20 ms): Phản ứng chậm hơn, giữ độ tự nhiên nhưng dễ lọt đỉnh âm thanh ngắn.",
        defaultValue = "5 ms"
    )
    val limiterReleaseMs = SettingHelpInfo(
        title = "Limiter Release",
        whatIsIt = "Thời gian bộ chặn trần nhả âm lượng trở lại bình thường sau khi âm thanh hết vượt ngưỡng.",
        effectGuide = "• Giảm (10–30 ms): Nhả nhanh.\n• Tăng (100–300 ms): Nhả từ từ êm tai hơn, tránh cảm giác âm lượng bị \"bơm\" giật cục.",
        defaultValue = "60 ms"
    )
    val silenceTrimDb = SettingHelpInfo(
        title = "Ngưỡng cắt khoảng lặng (Silence Trim)",
        whatIsIt = "Mức âm lượng tối thiểu (dBFS) để hệ thống phân biệt đâu là tiếng nói và đâu là khoảng lặng thừa ở đầu/đuôi file thu.",
        effectGuide = "• Tăng (gần -20 dBFS): Cắt gắt hơn — dễ cắt lẹm chữ nếu nói nhỏ.\n• Giảm (gần -55 dBFS): Giữ nhiều hơn — nếu thấp hơn sàn ồn phòng thì không cắt được khoảng lặng.",
        defaultValue = "-42 dBFS"
    )
    val maxHistoryCount = SettingHelpInfo(
        title = "Số bệnh nhân lưu lịch sử tối đa",
        whatIsIt = "Số lượng thẻ bệnh nhân tối đa được giữ lại trong danh sách Trang chủ.",
        effectGuide = "• Tăng: Xem lại/gọi lại được nhiều bệnh nhân hơn.\n• Giảm: Danh sách gọn nhẹ hơn.",
        defaultValue = "10"
    )
    val micTriggerMode = SettingHelpInfo(
        title = "Chế độ bấm nút Micro",
        whatIsIt = "Cách thao tác với nút \"Đọc tên bệnh nhân\" và \"Nói trực tiếp\".",
        effectGuide = "• Nhấn giữ: Giữ ngón tay để nói, buông tay để phát.\n• Chạm bật / tắt: Chạm 1 lần để bắt đầu thu, chạm lần nữa để dừng.",
        defaultValue = "Nhấn giữ để nói"
    )
    val swapRecordActionZones = SettingHelpInfo(
        title = "Đổi vị trí nút Lưu tên / Hủy",
        whatIsIt = "Đổi chỗ 2 vùng nổi phía trên nút thu âm (thuận tay trái hoặc tay phải).",
        effectGuide = "• Tắt: Hủy ở bên trái — Lưu tên ở bên phải.\n• Bật: Lưu tên ở bên trái — Hủy ở bên phải.",
        defaultValue = "Tắt (Hủy trái, Lưu tên phải)"
    )
    val keepBackgroundService = SettingHelpInfo(
        title = "Giữ nền (Chạy ngầm ổn định)",
        whatIsIt = "Chạy dịch vụ nền giúp Bluetooth và hàng đợi phát không bị hệ điều hành Android ngắt khi tắt màn hình.",
        effectGuide = "• Bật: Ổn định cho cả ca trực.\n• Tắt: Tiết kiệm pin hơn nhưng có thể bị ngưng phát khi khóa máy.",
        defaultValue = "Bật"
    )
    val keepScreenOn = SettingHelpInfo(
        title = "Giữ màn hình luôn sáng",
        whatIsIt = "Ngăn điện thoại tự khóa màn hình khi đang mở ứng dụng.",
        effectGuide = "• Bật: Luôn sẵn sàng bấm gọi bệnh nhân ngay lập tức.\n• Tắt: Điện thoại tự tắt màn hình theo cài đặt hệ thống.",
        defaultValue = "Bật"
    )
    val dimAfterIdle = SettingHelpInfo(
        title = "Tự giảm sáng khi rảnh",
        whatIsIt = "Sau một khoảng thời gian không thao tác, màn hình tự tối xuống để đỡ chói mắt và tiết kiệm pin.",
        effectGuide = "• Tăng/Giảm: Số giây chờ trước khi giảm sáng.\n• Về 0: Tắt tính năng tự giảm sáng.",
        defaultValue = "30 giây"
    )
    val dimBrightness = SettingHelpInfo(
        title = "Độ sáng khi treo chờ",
        whatIsIt = "Mức độ sáng màn hình khi chuyển sang chế độ nghỉ lúc rảnh.",
        effectGuide = "• Tăng: Vẫn nhìn rõ danh sách từ xa.\n• Giảm (1%): Tối tối đa để tiết kiệm pin.",
        defaultValue = "1%"
    )
    val statusDuration = SettingHelpInfo(
        title = "Thời gian hiện thông báo lỗi/trạng thái",
        whatIsIt = "Số giây hiển thị các thanh thông báo trạng thái hoặc cảnh báo ở phía trên danh sách.",
        effectGuide = "• Tăng: Đọc kỹ thông báo hơn.\n• Giảm: Thông báo tự ẩn nhanh hơn.",
        defaultValue = "5 giây"
    )
    val enableVoiceDebugArchive = SettingHelpInfo(
        title = "Lưu lịch sử giọng nói (Debug 2 ngày)",
        whatIsIt = "Tự động lưu bản sao raw.wav, output.wav và debug_info.json của mọi lượt gọi bệnh nhân trên luồng nền trong 2 ngày gần nhất.",
        effectGuide = "• Bật: Có thể export toàn bộ giọng nói theo ngày để kiểm tra nhiễu nền/DSP.\n• Tắt: Ngừng lưu thêm bản sao giọng nói mới.",
        defaultValue = "Bật"
    )
    val enableAmbientNoiseCapture = SettingHelpInfo(
        title = "Thu nhiễu nền khi rảnh (tiết kiệm pin)",
        whatIsIt = "Khi màn hình chuyển sang chế độ tiết kiệm pin trong giờ hành chính (Thứ 2–6, 8h30–11h30 & 14h–16h) và hệ thống rảnh, tự động thu 4 giây tiếng ồn phòng.",
        effectGuide = "• Bật: Thu mẫu nhiễu nền để đo noise floor thực tế; dừng ngay lập tức khi bạn chạm màn hình.\n• Tắt: Không thu âm nền lúc treo máy.",
        defaultValue = "Bật"
    )
}
