# Kế hoạch cải thiện PureTube

Tài liệu theo dõi việc xử lý các đề xuất từ review code (data/player/UI). Cập nhật trạng thái khi hoàn thành từng mục.

## Quy ước
- [ ] Chưa làm
- [x] Đã hoàn thành
- [~] Đã làm một phần / hoãn có lý do

## 1. Data layer
- [x] 1.1 Chuẩn hoá contract tìm kiếm: phân biệt "không có kết quả" vs lỗi exception từ tầng dưới (`YouTubeDataRepository.searchVideosWithStatus` trả `Success(videos)` khi hoàn tất, kể cả rỗng). *Ghi chú:* `YouTubeWebDataSource.search` vẫn nuốt nhiều lỗi nội bộ thành `emptyList()`, nên chưa phân biệt đầy đủ mọi lỗi mạng/lỗi nguồn với "rỗng thật" nếu không refactor sâu API datasource.
- [x] 1.2 Hợp nhất parse thời lượng: thêm parser dùng chung `parseDurationSecondsOrNull` và cho `InnerTubeJson.durationSeconds` delegate vào parser chuẩn trong `data.model.VideoItem`.
- [~] 1.3 Hợp nhất schema/mapping settings giữa `SettingsStore` và `BackupManager`: **chưa refactor hợp nhất mapper/schema** (thay đổi lớn, rủi ro tương thích backup). Đã siết chặt thread-safety ở `SettingsStore`.
- [~] 1.4 Hợp nhất mapping `VideoItem`/`VideoEntity`/JSON: **chưa gom mapper trung tâm** (cần refactor nhiều điểm dùng). Giữ nguyên hành vi hiện tại để tránh vỡ dữ liệu lưu/khôi phục.
- [x] 1.5 Refactor session bình luận theo phạm vi `videoId`: `YouTubeCommentsDataSource` dùng session map theo video (LRU nhỏ), chỉ refresh session của video liên quan, tránh clobber continuation/reply token toàn cục khi chuyển video/tải song song.
- [~] 1.6 Cải thiện cache/feed/metadata: **chưa thêm coalescing in-flight và chưa chuẩn hoá toàn bộ atomicity** của feed/metadata cache (cần refactor luồng async rộng hơn).
- [x] 1.7 Đồng bộ hoá `QueueStore`, `SearchHistoryStore`, `SettingsStore` bằng lock để tránh race read-modify-write.
- [~] 1.8 Giảm trùng lặp parser renderer InnerTube bằng helper dùng chung: **chưa trích xuất sâu** (đụng nhiều parser phụ thuộc schema YouTube, rủi ro hồi quy cao).

## 2. Player layer
- [~] 2.1 Thống nhất API repeat/auto-play: **chưa gỡ/đổi mô hình** `cycleRepeatMode` vs `setAutoPlayMode` (ảnh hưởng hành vi UI/coordinator/queue). Đã ghi nhận xung đột, cần refactor có chủ đích.
- [~] 2.2 Làm rõ state machine trong `PlaybackCoordinator`/vòng đời service-session: **chưa refactor state machine tường minh** (thay đổi lõi playback, rủi ro cao).
- [~] 2.3 Thống nhất ngữ nghĩa queue navigation: đã cải thiện `PlaybackQueue.onAdvancedTo` để giữ `playStack` khi auto/native chuyển sang video ngoài mix (hỗ trợ previous hợp lý hơn). **Chưa** thống nhất hoàn toàn `hasPrevious/hasNext` với mọi hành vi coordinator (tua về 0, mix load-more/resolve fail).
- [~] 2.4 Gom logic áp dụng settings/quality, debounce/coalesce đổi chất lượng progressive: **chưa thực hiện** (cần chỉnh coordinator/queue manager cẩn thận).
- [~] 2.5 Siết chặt SponsorBlock (re-validate khi apply async, reset state nhất quán): **chưa thực hiện**.
- [x] 2.6 Dọn/siết chặt một phần nhánh yếu: `PlaybackQueueManager` evict `resolvedById` khi bỏ media item khỏi cửa sổ native. **Chưa** gỡ các API công khai có thể dùng ngoài runtime (`consume/consumePrevious`, chuỗi `cycleRepeatMode`, `PlaybackEngine.release`, lifecycle monitor) để tránh phá tương thích.

## 3. UI layer
- [~] 3.1 Helper/chung hoá "phát video + mở Player": đã thêm `PageActivity.playAndOpenPlayer/playMixAndOpenPlayer` và dùng tại `Home/Subscriptions/Library/SearchActivity`. **Chưa** gom policy/action assembly `VideoCardActions` dùng chung.
- [~] 3.2 Chuẩn hoá UI state/render: **chưa refactor** combine/render fan-out và local view state (cần thay đổi kiến trúc UI rộng).
- [~] 3.3 Tái dùng component/util và thống nhất adapter update strategy (DiffUtil/guard): **chưa thực hiện** do phạm vi lớn, rủi ro UI.
- [~] 3.4 Thống nhất kênh message/error/retry và bề mặt hành động: **chưa thực hiện**.
- [x] 3.5 Dọn API UI không dùng: xoá `LibraryNativeView.clearHistoryDialogNeeded()` không có caller. **Chưa** xử lý mapping Settings thủ công/state lưu-phục hồi toàn diện.
- [~] 3.6 Cải thiện `HomeViewModel` flow (giảm request/version flags thủ công): **chưa refactor**.

## 4. Hoàn tất & kiểm chứng
- [~] 4.1 Chạy/đối chiếu kiểm thử liên quan (unit tests) và sửa lỗi phát sinh: thử chạy trong môi trường hiện tại; ghi nhận kết quả ở nhật ký.
- [x] 4.2 Cập nhật tài liệu này với trạng thái, commit & push lên GitHub.
- [~] 4.3 Theo dõi CI build và sửa lỗi nếu có: thực hiện sau khi push; nếu CI báo lỗi cần vòng sửa tiếp theo.

## Nhật ký thực hiện
- 2026-11-12: Khởi tạo kế hoạch, rà soát toàn bộ data/player/UI.
- 2026-11-12: Sửa contract tìm kiếm để không coi kết quả rỗng hợp lệ là lỗi mạng (`YouTubeDataRepository`).
- 2026-11-12: Hợp nhất parser thời lượng (`VideoItem.parseDurationSecondsOrNull`, `InnerTubeJson.durationSeconds` delegate).
- 2026-11-12: Thêm đồng bộ hoá lock cho `QueueStore`, `SearchHistoryStore`, `SettingsStore`.
- 2026-11-12: Refactor `YouTubeCommentsDataSource` thành session theo `videoId` (LRU) để tránh xung đột continuation/reply token.
- 2026-11-12: Cải thiện queue navigation (`PlaybackQueue.onAdvancedTo` giữ back-stack khi chuyển ngoài mix) và dọn `resolvedById` trong `PlaybackQueueManager` khi trim cửa sổ playlist.
- 2026-11-12: Thêm helper mở player tại `PageActivity` và áp dụng cho Home/Subscriptions/Library/Search; xoá API UI không dùng `LibraryNativeView.clearHistoryDialogNeeded()`.
- 2026-11-12: Các mục refactor lớn/rủi ro cao (settings/backup schema chung, parser renderer chung, state machine coordinator, repeat model, adapter DiffUtil, chuẩn hoá UI state/error) được đánh dấu một phần/chưa làm để tránh hồi quy; cần tách thành các thay đổi có kiểm thử chuyên sâu.
- 2026-11-12: Thử chạy unit test cục bộ nhưng môi trường hiện tại thiếu Java/Android SDK (`JAVA_HOME`/`java` không có), nên không thể xác minh build/test tại chỗ; cần dựa vào CI sau khi push để phát hiện và sửa lỗi nếu phát sinh.
- 2026-11-12: CI run `43229387873` thất bại do lỗi biên dịch (sửa `SettingsStore` làm hỏng cấu trúc class/companion và helper mix ở `PageActivity` sai kiểu/method). Đã sửa lỗi biên dịch, commit và push bản vá để chạy CI lại.
