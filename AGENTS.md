# Quy tắc bắt buộc cho mọi tác vụ UI — PureTube

Tài liệu này áp dụng cho **mọi** agent/AI/contributor sửa giao diện trong repo này.

1. **Đọc [`docs/UI_SYSTEM.md`](docs/UI_SYSTEM.md) trước khi chạm vào bất kỳ file UI nào.** Đó là nguồn thiết kế **duy nhất**. Nếu tài liệu đó mâu thuẫn với code, hãy sửa code cho đúng tài liệu (hoặc cập nhật tài liệu có chủ đích trong cùng commit), không được âm thầm làm khác.
2. PureTube **không sao chép YouTube**. Đừng lấy màu đỏ/xanh cố định, nhãn, bố cục hay hành vi của YouTube làm mẫu. Ngôn ngữ thiết kế của app là **Cinema Porcelain / Obsidian**: nền porcelain/obsidian, điểm nhấn đỏ PureTube, chữ Inter/Plus Jakarta Sans. Cảm hứng về *nguyên lý tương tác* (tua 10s, HUD ẩn) là được; bản sao thị giác thì không.
3. App là **Android View-based**: XML + custom `View` + `RecyclerView` + `ViewBinding`/`findViewById`. **Không thêm Jetpack Compose** vào UI. Không tạo `Fragment`, NavGraph hay menu XML mới nếu quyết định trong `UI_SYSTEM.md` chưa cho phép.
4. Mọi thay đổi phải sống tốt ở cả ba lớp: **Compact (<600dp)**, **Medium (600–839dp)**, **Expanded (>=840dp)**, kể cả split-screen và foldable 1:1 / 4:3. Không thiết kế riêng cho điện thoại rồi kéo dãn lên tablet.
5. Giữ nguyên hệ token `pure_*`, breakpoint trong `WindowSize.kt`, nguyên tắc shell của `PageActivity`, và chính sách player:
   - Một `PlayerView` duy nhất do `PlayerSurfaceHost` re-parent.
   - Fullscreen: cài đặt/danh sách phát dùng `PlayerFullscreenPanelView`, **không dùng chung** `BottomSheetDialog` của HUD.
   - Embedded: bình luận/mô tả/cài đặt/mix vẫn dùng sheet riêng của player.
   - Back: đóng sheet/panel → thoát fullscreen → thu nhỏ.
6. Mọi control tương tác phải có touch target **tối thiểu 48×48dp**, có `contentDescription`, hoạt động với TalkBack, font scale và reduced motion.
7. **Không tạo tài liệu UI mới.** Mọi cập nhật thiết kế đều ghi thẳng vào `docs/UI_SYSTEM.md`. Các file `docs/IMPROVEMENT_PLAN.md`, `docs/local-subscriptions.md`, `docs/releases/*`, `docs/INNERTUBE_HOME_SEARCH_SURVEY.md` là lịch sử/khảo sát, **không phải nguồn thiết kế**.
8. Các tài liệu sau đã bị xoá vì lỗi thời và **không được tạo lại/nhẩm theo**: `docs/PLAYER_REDESIGN.md`, `docs/PLAYER_UI_BUG_REPORT.md`, `docs/TUBULAR_RESEARCH.md`.
9. Trước khi báo "xong", chạy qua **Checklist nghiệm thu** ở cuối `docs/UI_SYSTEM.md`. Thiếu mục nào thì chưa xong.
