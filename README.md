# PureTube

Trình phát YouTube gọn nhẹ cho Android: xem video không quảng cáo, phát nền, hình trong hình (PiP) và lưu thư viện cá nhân ngay trên thiết bị.

PureTube lấy dữ liệu công khai từ YouTube thông qua [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) và phát trực tiếp bằng AndroidX Media3 (ExoPlayer). Ứng dụng **không** dùng API key, không có tài khoản, không gửi dữ liệu xem lên máy chủ nào.

## Tính năng

### Xem video
- Tìm kiếm video, gợi ý từ khóa thật từ YouTube, tìm bằng giọng nói.
- Dán liên kết YouTube / Shorts / youtu.be để phát ngay, hoặc mở link YouTube trực tiếp bằng PureTube (deep link).
- Trình phát DASH/HLS/MP4 với tự động chuyển nguồn khi một nguồn lỗi.
- Chọn chất lượng tối đa (Tự động, 1080p, 720p, 480p, 360p...), tốc độ phát 0.5x–2x.
- Tua 10 giây bằng double-tap trái/phải (kiểu YouTube), double-tap giữa để phát/tạm dừng; kéo thanh tua, xem trực tiếp (live) có nhãn riêng.
- Tự bỏ qua đoạn tài trợ/quảng cáo trong video bằng dữ liệu cộng đồng SponsorBlock (sponsor, self-promo, tương tác...; hiện thông báo khi tua và có thể tắt trong Cài đặt).
- Tự phát video liên quan khi hết video (có thể tắt trong Cài đặt).
- Tiếp tục xem từ vị trí đã dừng, thanh tiến độ hiển thị trên thẻ video và trong Thư viện.

### Phát nền & PiP
- Player dùng chung ở cấp tiến trình: thu nhỏ trình phát vẫn tiếp tục phát audio.
- `MediaSessionService` + notification điều khiển (phát/tạm dừng, chuyển bài) trên lock screen và tai nghe Bluetooth.
- Tự chuyển PiP khi rời ứng dụng (có thể tắt), hoặc bấm nút PiP trong trình phát.
- Toàn màn hình ngang, ẩn thanh hệ thống, thoát bằng nút Back hoặc nút thu nhỏ.
- Hẹn giờ tắt (sleep timer) 15–60 phút.

### Thư viện & dữ liệu
- Yêu thích và Xem sau lưu bằng Room, sắp xếp theo thời điểm thêm.
- Lịch sử xem kèm tiến độ, nhóm theo Hôm nay / Hôm qua / ngày cụ thể.
- Tìm kiếm trong Thư viện, xoá từng video khỏi lịch sử hoặc xoá toàn bộ.
- Lịch sử tìm kiếm lưu trên thiết bị, xoá từng từ khoá.
- Mọi cài đặt (phát nền, tự phát tiếp, PiP, tốc độ, chất lượng, resume, SponsorBlock) được lưu qua các phiên.

## Yêu cầu

- Android 7.0 (API 24) trở lên.
- Kết nối mạng để tải feed, tìm kiếm và phát video.
- Để build: JDK 21, Android SDK Platform 36, Gradle wrapper đi kèm.

## Build

```bash
# APK debug
./gradlew assembleDebug
# APK release (cần biến môi trường KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD)
./gradlew assembleRelease
```

APK debug nằm ở `app/build/outputs/apk/debug/`. GitHub Actions tự build APK debug cho mỗi lần push lên `main` và đính kèm artifact.

Chạy kiểm thử:

```bash
./gradlew testDebugUnitTest
```

## Kiến trúc

```
MainActivity (Compose UI, PiP, deep link, immersive)
    └── MainViewModel (nguồn sự thật duy nhất: feed, tìm kiếm, thư viện, cài đặt)
            ├── YouTubeDataRepository
            │       ├── NewPipeDataSource       # trích xuất metadata + URL stream
            │       ├── YouTubeWebDataSource    # dự phòng khi extractor lỗi
            │       └── SearchSuggestionDataSource
            ├── Room (VideoDao)                 # yêu thích, xem sau, lịch sử
            ├── SettingsStore / SearchHistoryStore
            └── PlaybackEngineProvider          # ExoPlayer duy nhất
                    └── PlaybackService         # MediaSession + foreground notification
```

- `PlaybackEngine` sở hữu một `ExoPlayer` duy nhất cho toàn bộ tiến trình. UI không tạo/giải phóng player, nên việc chuyển tab, thu nhỏ hay xoay màn hình không làm mất audio.
- Tiến độ phát nằm trong `PlaybackPosition` tách khỏi `PurePlayerState`, nên ticker 500 ms chỉ recompose phần HUD/mini player.
- Không còn phụ thuộc Firebase, Retrofit, Moshi hay plugin secrets.

## Quyền riêng tư

- Không có quảng cáo, không analytics, không tài khoản.
- Lịch sử xem, yêu thích, xem sau, lịch sử tìm kiếm và cài đặt chỉ nằm trên thiết bị.
- Ứng dụng chỉ dùng mạng để lấy dữ liệu công khai từ YouTube.

## Giới hạn đã biết

- Chưa hỗ trợ Cast, tải video ngoại tuyến, Shorts dạng cuộn dọc và trang kênh đầy đủ.
- Playlist/queue đầy đủ và phân trang feed chưa có; feed được trộn từ một số truy vấn.
- Việc trích xuất phụ thuộc vào NewPipe Extractor; khi YouTube thay đổi giao thức, một số video có thể cần bản cập nhật extractor.

## Giấy phép & ghi công

- PureTube phát hành theo [GNU General Public License v3.0](LICENSE).
- [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) © Team NewPipe, giấy phép GPL-3.0.
- [AndroidX Media3](https://github.com/androidx/media) © The Android Open Source Project, giấy phép Apache-2.0.
- PureTube không liên kết, không được tài trợ và không được xác nhận bởi YouTube/Google. Người dùng tự chịu trách nhiệm tuân thủ điều khoản dịch vụ của nền tảng.

Mã nguồn: <https://github.com/luxysiv/PureTube>
