# Kế hoạch cải thiện PureTube

Tài liệu theo dõi việc xử lý các đề xuất từ review code (data/player/UI). Cập nhật trạng thái khi hoàn thành từng mục.

## Quy ước
- [ ] Chưa làm
- [x] Đã hoàn thành
- [~] Đã làm một phần / hoãn có lý do

## 1. Data layer
- [x] 1.1 Chuẩn hoá contract tìm kiếm: `YouTubeDataRepository.searchVideosWithStatus` trả `Success(videos)` khi hoàn tất (kể cả rỗng), không map rỗng thành `Failure(Network)`. `YouTubeWebDataSource.search`/nguồn con phân biệt parse thành công (trả danh sách, có thể rỗng) với thất bại nguồn (mạng/cấu hình/parse/response lỗi) và ném lỗi khi mọi nguồn thất bại, để tầng repository/UI phân biệt "không có kết quả" với lỗi.
- [x] 1.2 Hợp nhất parse thời lượng: thêm `parseDurationSecondsOrNull` dùng chung và cho `InnerTubeJson.durationSeconds` delegate vào parser chuẩn trong `data.model.VideoItem`.
- [x] 1.3 Hợp nhất schema/mapping settings: tạo `SettingsCodec` dùng chung cho serialize/parse `AppSettings` (JSON backup) và parse/encode sponsor modes/whitelist; `BackupManager` và `SettingsStore` dùng chung codec để giảm lệch schema/default/mapping.
- [x] 1.4 Hợp nhất mapping `VideoItem`/`VideoEntity`/JSON: thêm `videoThumbnailUrl(id)` và `VideoItem.withMappedDefaults()` làm nguồn duy nhất cho thumbnail dự phòng; `VideoEntity.toVideoItem()` dùng cùng helper. `VideoJson` là codec JSON trung tâm: mọi `VideoItem` được ghi qua `VideoEntity` (khóa chuẩn `videoId`) và đọc lại qua `VideoEntity`, vẫn chấp nhận khóa `id` cũ để không mất hàng đợi/now-playing đã lưu.
- [x] 1.5 Refactor session bình luận theo phạm vi `videoId`: `YouTubeCommentsDataSource` dùng session map theo video (LRU nhỏ), chỉ refresh session của video liên quan, tránh clobber continuation/reply token toàn cục.
- [x] 1.6 Cải thiện cache/metadata: thêm `ExpiringLruCache` dùng chung (TTL + LRU + lock nội bộ); `YouTubeMetadataDataSource` dùng cache này và coalesce request in-flight cùng `videoId`; feed của `YouTubeDataRepository` dùng cùng cache và coalesce request đồng thời theo danh mục bằng `Mutex` + double-check, nên tab/luồng trùng nhau chỉ đi mạng một lần.
- [x] 1.7 Đồng bộ hoá `QueueStore`, `SearchHistoryStore`, `SettingsStore` bằng lock để tránh race read-modify-write.
- [x] 1.8 Giảm trùng lặp parser renderer InnerTube: trích xuất `InnerTubeVideoMapping` dùng chung cho channelId/byline, thumbnail/avatar, thời lượng và toàn bộ mapping `videoRenderer`/`gridVideoRenderer`/`playlistVideoRenderer`, `playlistPanelVideoRenderer`, `lockupViewModel`; `YouTubeWebDataSource` và `YouTubeMetadataDataSource` đều delegate về mapper này (không còn bản sao parser trong từng nguồn).

## 2. Player layer
- [x] 2.1 Thống nhất API repeat/auto-play: `PlaybackCoordinator.cycleRepeatMode()` suy ra chế độ hiện tại và chuyển qua `setAutoPlayMode(next)` để đồng bộ `RepeatMode`, `autoNext` và `pauseAtEndOfMediaItems` theo một mô hình nhất quán.
- [x] 2.2 Làm rõ state machine trong `PlaybackCoordinator`/vòng đời phiên phát: thêm `SessionPhase` (`IDLE/RESOLVING/READY/FAILED/CLOSED`) với bảng chuyển trạng thái tường minh trong `PlaybackSessionMachine` (`canTransitionTo` + `transitionTo` trả `false` thay vì ném lỗi); coordinator dùng machine này cho mọi lần đổi pha, expose `sessionPhase: StateFlow<SessionPhase>` và bỏ enum/field rải rác. Có unit test cho luồng hợp lệ, retry và chuyển đổi không hợp lệ.
- [x] 2.3 Thống nhất ngữ nghĩa queue navigation: thêm contract `PlaybackNavigation` (`NativeNext/NativePrevious/SeekToStart/LoadMoreMix/None/Play`) với `PlaybackQueue.nextNavigation()`/`previousNavigation()`; coordinator chỉ thi hành quyết định của hàng đợi cho cả next/previous (native playlist, tua về đầu khi quá 3 giây, playStack/mix, tải thêm mix). `onAdvancedTo` giữ `playStack` khi auto/native chuyển ngoài mix; `hasPrevious/hasNext` phản ánh target khả dụng + `mix.hasMore`. Có unit test cho mọi nhánh navigation.
- [x] 2.4 Gom/debounce áp dụng quality cho nguồn progressive: `applyNetworkQuality` áp track constraints ngay cho adaptive nhưng debounce việc `applyProgressiveQuality` (rebuild media items) để tránh thrash khi mạng/cài đặt đổi nhanh.
- [x] 2.5 Siết chặt SponsorBlock: cancel/reset state khi load/reset/settings đổi, re-validate điều kiện (enabled/whitelist/video hiện tại) trước khi apply segments async, dọn manual/unskip/grace state khi cần, và chỉ skip/check khi ngữ cảnh còn hợp lệ.
- [x] 2.6 Dọn/siết chặt nhánh yếu: xoá API không dùng `PlaybackQueue.consumePrevious()`; `PlaybackQueueManager` evict `resolvedById` khi trim cửa sổ native. *Giữ lại có chủ đích (tương thích/public API nội bộ):* `PlaybackQueue.consume()` (đang dùng), chuỗi `cycleRepeatMode` (đã thống nhất hành vi), `PlaybackEngine.release()` và lifecycle network monitor (phục vụ vòng đời cấp process/khả năng tái sử dụng, chưa gỡ để tránh ảnh hưởng runtime).

## 3. UI layer
- [~] 3.1 Helper/chung hoá "phát video + mở Player" và policy/action assembly: đã có `PageActivity.playAndOpenPlayer(...)` và áp dụng cho Home/Subscriptions/Library/Search; `HomeActivity` dùng luồng riêng cho `playHomeMix` đúng kiểu `HomeMix`. `VideoCardActions` đã tồn tại nhưng **chưa gom toàn bộ policy/action assembly dùng chung** giữa các màn.
- [~] 3.2 Chuẩn hoá UI state/render (giảm combine lồng/side-effect/fan-out): **chưa refactor kiến trúc render/state**. Các view/native screen hiện phụ thuộc nhiều state nguồn và callback; thay đổi lớn cần kiểm thử UI thủ công/rộng.
- [~] 3.3 Tái dùng component/util và thống nhất adapter update strategy (DiffUtil/guard): đã thay một số cập nhật `notifyDataSetChanged` bằng cập nhật mục tiêu (`notifyItemChanged`) cho adapter chip danh mục Home và chip tab Library, và chuyển `LibraryNativeView`, `SubscriptionsNativeView`, `SearchNativeView`, `SettingsNativeView` (adapter submit, so sánh nội dung hiển thị) sang `DiffUtil` cho danh sách row/video/channel/settings; **chưa chuyển toàn bộ adapter/view phức tạp khác** (Home feed adapter nhiều loại row/span/state, một số `notifyDataSetChanged` theo thay đổi layout/span, Player/các nơi còn lại) do rủi ro hồi quy hiển thị/state.
- [~] 3.4 Thống nhất kênh message/error/retry và bề mặt hành động: **chưa hợp nhất hoàn toàn** giữa global/local message, error surface và retry affordance của từng màn.
- [~] 3.5 Dọn API UI không dùng/ít giá trị: đã xoá `LibraryNativeView.clearHistoryDialogNeeded()` không có caller. **Chưa** xử lý toàn diện mapping Settings thủ công và state lưu/khôi phục phù hợp trên mọi màn.
- [~] 3.6 Cải thiện `HomeViewModel` flow (giảm request/version flags thủ công): đã đơn giản hoá tải mix/gợi ý (bỏ `Job` thủ công, giữ request-id + seed guard + xử lý stale response/loading an toàn hơn) trong khi vẫn dựa trên `collect` lịch sử; **chưa refactor hoàn toàn** sang luồng declarative (`flatMapLatest`/state flow operators) vì cần kiểm chứng hành vi/tab/history kỹ.

## 4. Hoàn tất & kiểm chứng
- [~] 4.1 Chạy/đối chiếu kiểm thử liên quan (unit tests) và sửa lỗi phát sinh: môi trường local thiếu Java/Android SDK nên không chạy được test/build tại chỗ; đã dựa vào CI để phát hiện và sửa lỗi compile phát sinh.
- [x] 4.2 Cập nhật tài liệu này với trạng thái, commit & push lên GitHub.
- [x] 4.3 Theo dõi CI build và sửa lỗi nếu có: đã đọc log run thất bại, sửa lỗi compile, push lại và xác nhận CI xanh.

## Nhật ký thực hiện
- 2026-11-12: Khởi tạo kế hoạch, rà soát toàn bộ data/player/UI.
- 2026-11-12: Sửa contract tìm kiếm để không coi kết quả rỗng hợp lệ là lỗi mạng (`YouTubeDataRepository`).
- 2026-11-12: Hợp nhất parser thời lượng (`VideoItem.parseDurationSecondsOrNull`, `InnerTubeJson.durationSeconds` delegate).
- 2026-11-12: Thêm đồng bộ hoá lock cho `QueueStore`, `SearchHistoryStore`, `SettingsStore`.
- 2026-11-12: Refactor `YouTubeCommentsDataSource` thành session theo `videoId` (LRU) để tránh xung đột continuation/reply token.
- 2026-11-12: Cải thiện queue navigation (`PlaybackQueue.onAdvancedTo` giữ back-stack khi chuyển ngoài mix) và dọn `resolvedById` trong `PlaybackQueueManager` khi trim cửa sổ playlist.
- 2026-11-12: Thêm helper mở player tại `PageActivity` và áp dụng cho Home/Subscriptions/Library/Search; xoá API UI không dùng `LibraryNativeView.clearHistoryDialogNeeded()`.
- 2026-11-12: Thử chạy unit test cục bộ nhưng môi trường hiện tại thiếu Java/Android SDK (`JAVA_HOME`/`java` không có), nên không thể xác minh build/test tại chỗ.
- 2026-11-12: CI run `43229387873` (`c5a8e7f`) thất bại do lỗi biên dịch (`SettingsStore` hỏng cấu trúc, helper mix ở `PageActivity` sai kiểu/method). Đã sửa, commit `e79d485` và push; CI run `43230683482` xanh (unit tests/build/release publish pass).
- 2026-11-12 (tiếp tục): Hợp nhất mapping settings qua `SettingsCodec` (`SettingsStore` + `BackupManager`), chuẩn hoá fallback thumbnail khi decode `VideoEntity` JSON, cải thiện metadata cache theo `videoId` + coalesce in-flight (`YouTubeMetadataDataSource`), siết SponsorBlock (re-validate/reset/cancel/apply an toàn), thống nhất repeat/auto-play (`cycleRepeatMode` -> `setAutoPlayMode`), debounce áp dụng quality progressive, xoá `PlaybackQueue.consumePrevious()` không dùng.
- 2026-11-12 (tiếp tục): CI run `43234351753` (`8d87799`) thất bại ở `compileDebugKotlin` do thiếu import `SponsorMode`/`defaultSponsorCategoryModes` trong `SettingsStore` sau refactor; đã sửa import/encode an toàn trong `SettingsCodec`, push `d9daaa8`.
- 2026-11-12 (tiếp tục): CI run `43234980711` (`d9daaa8`) **thành công** (Run unit tests ✓, Build Release APK ✓, Publish Pre-release APK ✓). Các annotation còn lại là cảnh báo môi trường/tooling (Node 20 actions deprecate, setup-java v4 notice, ubuntu-latest migration, KSP warning) nhưng job xanh.
- 2026-11-12 (tiếp tục): Commit docs `270a323` đã được push lên `origin/main`; CI run `43236006144` (Build APK, docs-only update) **thành công**. Repo sạch, không còn thay đổi dang dở.
- 2026-11-12 (tiếp tục): Cải thiện thêm 2.3 (`PlaybackQueue.hasPrevious` phản ánh khả năng quay lại/tua đầu khi có video hiện tại) và 3.6 (`HomeViewModel` bỏ `Job` thủ công, giữ request-id/seed guard chống stale response). Commit/push và theo dõi CI.
- 2026-11-12 (tiếp tục): Tiếp tục giảm trùng lặp parser renderer trong `YouTubeWebDataSource` (helper channel/thumbnail/avatar dùng chung) và giảm `notifyDataSetChanged` ở adapter chip Home/Library bằng cập nhật mục tiêu; commit `26b4ad8`, CI run `43238754277` **thành công**.
- 2026-11-12 (tiếp tục): Hoàn thiện hơn 1.1 (phân biệt parse thành công/rỗng với lỗi mọi nguồn tìm kiếm trong `YouTubeWebDataSource`) và tiến bước 2.2 (`SessionPhase` trong `PlaybackCoordinator`); commit `f334907` đẩy lên `origin/main` nhưng CI run `43239942076` **thất bại** (`:app:compileDebugKotlin`, `Unresolved reference 'SessionPhase'`) do thiếu khai báo enum/field khi tích hợp pha phiên phát.
- 2026-11-12 (tiếp tục): Sửa compile (`SessionPhase` enum/field + chuyển pha RESOLVING) và tiếp tục 3.3 (DiffUtil cho adapter Library/Subscriptions/Search, `SortChips` mang `selectedIndex`); commit `4a6843d`, CI run `43240815014` **thành công**.
- 2026-11-12 (tiếp tục): Tiếp tục 3.3 (DiffUtil cho submit adapter `SettingsNativeView`, so sánh field hiển thị thay vì `notifyDataSetChanged` toàn bộ); commit `a57bca0`, CI run `43242230168` **thành công**.
- 2026-11-12 (tiếp tục): Tối ưu tiếp 3.3 cho `HomeAdapter` (khi chỉ đổi state hiển thị mà rows giữ nguyên, dùng cập nhật theo phạm vi thay vì `notifyDataSetChanged` toàn bộ); commit `3ae6eb4`, CI run `43243660915` **thành công**.
- 2026-11-12 (tiếp tục): Các mục kiến trúc lớn còn lại (1.4/1.6/1.8 sâu hơn, 2.2 state machine coordinator/service đầy đủ, 2.3 contract điều hướng thống nhất hoàn toàn, 3.1-3.6 refactor/unify/DiffUtil đầy đủ cho Home feed phức tạp và error/retry surfaces) cần thay đổi tách nhỏ, thiết kế và kiểm thử chuyên sâu (CI hiện xác nhận compile/unit/build/publish; môi trường local không chạy được Gradle/Android tests) để hoàn tất an toàn.
- 2026-11-12 (tiếp tục): Hoàn tất 1.4 (mapping thumbnail/JSON dùng chung qua `VideoEntity`), 1.6 (thêm `ExpiringLruCache`, coalesce feed theo danh mục bằng `Mutex`), 1.8 (`InnerTubeVideoMapping` dùng chung cho mọi parser video), 2.2 (`PlaybackSessionMachine` + bảng chuyển pha, expose `sessionPhase`) và 2.3 (`PlaybackNavigation` cho next/previous). Thêm unit test `VideoJsonTest`, `ExpiringLruCacheTest`, `PlaybackSessionMachineTest` và mở rộng `PlaybackQueueTest`.
