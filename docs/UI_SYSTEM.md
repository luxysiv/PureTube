# PureTube UI System — nguồn thiết kế duy nhất

> **Trạng thái:** BẮT BUỘC. Mọi thay đổi giao diện phải tuân theo tài liệu này.  
> **Áp dụng cho:** mọi agent/AI/contributor, mọi Activity/custom View/XML/drawable/string liên quan đến UI.  
> **Cập nhật:** 2026-11-26.  
> **Đọc kèm:** [`../AGENTS.md`](../AGENTS.md).

Nếu tài liệu này mâu thuẫn với code, **code là sai** (trừ khi commit đó cũng cập nhật có chủ đích tài liệu này). Không được viện dẫn docs cũ, không được làm theo YouTube, không được tự dựng phong cách riêng.

---

## 0. Nguyên tắc định vị

PureTube là trình phát media **của người dùng**, không phải bản sao thị giác của YouTube.

- **Không** dùng `#FF0000`, `#065FD4`, `#3EA6FF` hay bất kỳ palette cố định "YouTube-like" nào.
- **Không** copy nhãn, icon, bố cục hay chuyển động của YouTube.
- Có thể kế thừa *nguyên lý tương tác* đã được kiểm chứng (tua 10s, HUD tự ẩn, mini player, list-detail), nhưng phải thể hiện bằng ngôn ngữ riêng: **Cinema Porcelain / Obsidian**.
- Mọi quyết định thị giác phải phục vụ 3 mục tiêu: **đọc được nội dung nhanh**, **điều khiển được bằng một tay trên điện thoại**, **không lãng phí không gian trên tablet/fold**.

### Ưu tiên khi thiết kế

1. Nội dung (thumbnail, tiêu đề, video) trước trang trí.
2. Thao tác chính (phát, tua, đóng, retry) luôn nằm trong vùng dễ chạm.
3. Một hành động chính cho mỗi màn hình; các hành động phụ lùi vào menu/sheet.
4. Tăng **số cột/pane** khi rộng ra, không chỉ phóng to font và card.
5. Giữ trạng thái khi xoay, gập/mở, split-screen; không reset cuộn, phát, sheet đang mở.

---

## 1. Nguồn nghiên cứu

Tài liệu này đối chiếu với các nguồn chính thức sau (truy cập 2026-11-26):

| Chủ đề | Nguồn |
| --- | --- |
| Canonical layouts (feed, list-detail, supporting pane) | <https://developer.android.com/develop/adaptive-apps/guides/canonical-layouts> (cập nhật 2026-11-10) và <https://m3.material.io/foundations/layout/canonical-layouts> |
| Window size classes | <https://developer.android.com/develop/adaptive-apps/guides/use-window-size-classes>, <https://developer.android.com/develop/ui/views/layout/use-window-size-classes> |
| Responsive/adaptive với Views | <https://developer.android.com/develop/ui/views/layout/responsive-adaptive-design-with-views> |
| Foldable / posture / hinge | <https://developer.android.com/develop/adaptive-apps/guides/foldables/make-your-app-fold-aware>, <https://developer.android.com/develop/adaptive-apps/guides/foldables/learn-about-foldables>, <https://developer.android.com/develop/adaptive-apps/guides/foldables/trifolds-and-landscape-foldables> |
| Color roles | <https://m3.material.io/styles/color/roles> |
| Typography / motion / shape | <https://m3.material.io/get-started>, <https://m3.material.io/styles/motion/overview/specs>, <https://m3.material.io/styles/shape/overview-principles> |
| Touch target & accessibility | <https://support.google.com/accessibility/android/answer/7101858>, <https://developer.android.com/guide/topics/ui/accessibility/apps> |

Các ngưỡng và giá trị dưới đây là phiên bản đã được **PureTube hoá**; không thay bằng giá trị mẫu từ tài liệu khác.

---

## 2. Foundations

### 2.1 Theme

File: `app/src/main/res/values/themes.xml`

- Parent: `Theme.Material3.DayNight.NoActionBar`.
- `colorPrimary`, `colorOnPrimary`, `colorSurface`, `colorOnSurface`, … đều map sang token `pure_*`.
- Status bar / navigation bar trong suốt; nội dung tự xử lý inset (xem §4.4).
- Font body mặc định: `@font/inter`.
- Dialog: `ShapeAppearance.Material3.Corner.ExtraLarge`, `cornerSize = 24dp`.

**Cấm:** hard-code màu trong XML/code thay vì `pure_*`, trừ scrim của video (bảng §2.3) vì video lúc nào cũng nền tối.

### 2.2 Bảng màu

#### Light — `values/colors.xml`

| Nhóm | Token | Giá trị |
| --- | --- | --- |
| Primary | `pure_primary` | `#FFE62117` |
|  | `pure_on_primary` | `#FFFFFFFF` |
|  | `pure_primary_container` | `#FFFDE5E4` |
|  | `pure_on_primary_container` | `#FFA3120B` |
| Surface | `pure_background` | `#FFF5F6FA` |
|  | `pure_surface` | `#FFFFFFFF` |
|  | `pure_surface_variant` | `#FFECEFF6` |
|  | `pure_surface_container_low` | `#FFEDF0F7` |
|  | `pure_surface_container` | `#FFE3E7F0` |
|  | `pure_surface_container_high` | `#FFD6DCE9` |
|  | `pure_tertiary` | `#FF155EEF` |
| Hero/card | `pure_hero_surface` | `#FFFFF7F6` |
|  | `pure_hero_stroke` | `#FFF6D4D2` |
|  | `pure_card_stroke` | `#FFE4E8F2` |
|  | `pure_illustration_frame` | `#FFF1F3F9` |
| Nội dung | `pure_on_background` / `pure_on_surface` | `#FF10131A` |
|  | `pure_on_surface_variant` | `#FF565E70` |
|  | `pure_outline` | `#FF788296` |
|  | `pure_outline_variant` | `#FFDFE4EE` |
| Navigation | `pure_nav_selected` | `#FF10131A` |
|  | `pure_nav_unselected` | `#FF636B7D` |
|  | `pure_nav_selected_bg` | `#FFE5E9F3` |
|  | `pure_nav_pill_bg` | `#FFFCE2E0` |
|  | `pure_nav_pill_icon` | `#FFD61910` |
| Mini player | `pure_mini_player_surface` | `#FFFFFFFF` |
|  | `pure_mini_player_stroke` | `#FFD9DFEC` |
|  | `pure_progress_track` | `#1F10131A` |
|  | `pure_progress_fill` | `#FFE62117` |

#### Dark — `values-night/colors.xml`

| Nhóm | Token | Giá trị |
| --- | --- | --- |
| Primary | `pure_primary` | `#FFFF4D45` |
|  | `pure_on_primary` | `#FFFFFFFF` |
|  | `pure_primary_container` | `#FF3D171A` |
|  | `pure_on_primary_container` | `#FFFF9893` |
| Surface | `pure_background` | `#FF0B0D12` |
|  | `pure_surface` | `#FF131720` |
|  | `pure_surface_variant` | `#FF1E2432` |
|  | `pure_surface_container_low` | `#FF191E2A` |
|  | `pure_surface_container` | `#FF222838` |
|  | `pure_surface_container_high` | `#FF2C3447` |
|  | `pure_tertiary` | `#FF70AAFF` |
| Hero/card | `pure_hero_surface` | `#FF1A171D` |
|  | `pure_hero_stroke` | `#FF3A2428` |
|  | `pure_card_stroke` | `#FF222836` |
|  | `pure_illustration_frame` | `#FF1A1F2B` |
| Nội dung | `pure_on_background` / `pure_on_surface` | `#FFF4F6FA` |
|  | `pure_on_surface_variant` | `#FF99A2B4` |
|  | `pure_outline` | `#FF6E788C` |
|  | `pure_outline_variant` | `#FF242A38` |
| Navigation | `pure_nav_selected` | `#FFF4F6FA` |
|  | `pure_nav_unselected` | `#FF939CAF` |
|  | `pure_nav_selected_bg` | `#FF232938` |
|  | `pure_nav_pill_bg` | `#FF3D181B` |
|  | `pure_nav_pill_icon` | `#FFFF726B` |
| Mini player | `pure_mini_player_surface` | `#FF171C27` |
|  | `pure_mini_player_stroke` | `#FF2B3243` |
|  | `pure_progress_track` | `#2BF4F6FA` |
|  | `pure_progress_fill` | `#FFFF4D45` |

#### Scrim/HUD video (cố định, không đổi theo DayNight)

| Token | Giá trị | Dùng cho |
| --- | --- | --- |
| `pure_player_on_scrim` | `#FFFFFFFF` | Chữ/icon trên video |
| `pure_player_on_scrim_secondary` | `#CCFFFFFF` | Phụ đề thông tin |
| `pure_player_on_scrim_tertiary` | `#94FFFFFF` | Nhãn yếu |
| `pure_player_scrim_control` | `#66000000` | Nền control |
| `pure_player_scrim_solid` | `#F2090B10` | Nền surface/video khi che khoá |
| `pure_player_scrim_panel` | `#96000000` | Scrim sau panel fullscreen |
| `pure_player_scrim_strong` | `#CC000000` | Gradient mạnh dưới HUD |
| `pure_player_scrim_medium` | `#80000000` | Gradient vừa/phụ đề có bóng |
| `pure_player_scrim_transparent` | `#00000000` | Nền trong suốt của control |
| `pure_player_surface_soft` | `#80090B10` | Pill/nền mềm trên video |
| `pure_player_video_scrim` | `#D9090B10` | Lớp tối video khi mở sheet |
| `pure_player_ripple` | `#40FFFFFF` | Ripple control trên video |
| `pure_player_ripple_faint` | `#26FFFFFF` | Ripple nhạt cho control phụ |
| `pure_player_live_badge` | `#FFE62117` | Huy hiệu LIVE |
| `pure_player_surface_pill` | `#EB0B0E14` | Pill trên video |

Màu nội dung dữ liệu (dùng chung sáng/tối, **không** phải tín hiệu UI): `pure_avatar_1…8` cho nền avatar khi kênh chưa có ảnh; `pure_sponsor_sponsor`, `pure_sponsor_self_promo`, `pure_sponsor_interaction`, `pure_sponsor_intro`, `pure_sponsor_outro`, `pure_sponsor_preview`, `pure_sponsor_music`, `pure_sponsor_filler`, `pure_sponsor_highlight` cho marker SponsorBlock. Không được dùng các màu này cho nút, chip hay điều hướng.

**Pairing bắt buộc:** `primary ⇄ on_primary`, `primary_container ⇄ on_primary_container`, `surface/surface_container_* ⇄ on_surface`, `on_surface_variant` chỉ cho thông tin phụ. Dùng `outline` cho ranh giới quan trọng (3:1), `outline_variant` cho divider trang trí. Không đặt `on_surface` lên `primary_container`.

### 2.3 Typography

- Font chữ: `@font/inter` cho body/UI thường; `@font/plus_jakarta_sans` cho headline, tiêu đề trang, brand và nhãn có cá tính.
- Chỉ dùng scale sau cho code/XML mới. Các size cũ `10/13.5/17/19/21/22sp` là legacy; khi sửa thì quy về size gần nhất trong bảng.

| Vai trò | Size / line-height | Font | Weight | Dùng cho |
| --- | --- | --- | --- | --- |
| Display | 24/32sp | Plus Jakarta Sans | Bold | Tiêu đề trang lớn, empty-state headline |
| Headline | 20/28sp | Plus Jakarta Sans | Bold | Tiêu đề sheet/panel |
| Title Large | 18/24sp | Plus Jakarta Sans | Bold | Tiêu đề player panel, brand drawer |
| Title Medium | 16/24sp | Plus Jakarta Sans | SemiBold | Tiêu đề card, tiêu đề video |
| Title Small | 14/20sp | Plus Jakarta Sans | SemiBold | Tiêu đề danh sách nhỏ, drawer row |
| Body Large | 16/24sp | Inter | Regular | Nội dung chính, mô tả ngắn |
| Body Medium | 14/20sp | Inter | Regular | Metadata, channel, count |
| Body Small | 12/16sp | Inter | Regular | Thời lượng, ngày, phụ thông tin |
| Label Large | 14/20sp | Inter | Medium | Nút, row hành động |
| Label Medium | 12/16sp | Inter | Medium | Chip, tab, nav label |
| Label Small | 11/16sp | Inter | Medium | Bottom nav/rail label (chỉ ở đây) |

Quy tắc:
- Tối đa **hai weight** trong cùng một khối nội dung (thường Regular + Bold/SemiBold).
- Không dùng chữ <11sp. Không dùng `ALL_CAPS` cho nội dung dài.
- Tiêu đề tối đa 2 dòng ở card; metadata tối đa 1 dòng, ellipsize cuối.
- Test với font scale 1.3 và 2.0: không cắt chữ, không chồng control.

### 2.4 Spacing & layout grid

Base unit: **4dp**. Scale được phép: `4 · 8 · 12 · 16 · 24 · 32dp`.

| Ngữ cảnh | Compact | Medium | Expanded |
| --- | --- | --- | --- |
| Margin ngang nội dung | 16dp | 24dp | 32dp |
| Khoảng giữa card/lane | 12dp | 16dp | 16–24dp |
| Padding card | 12dp | 12–16dp | 16dp |
| Khoảng giữa tiêu đề và nội dung | 8dp | 8dp | 12dp |
| Khoảng giữa nhóm lớn | 24dp | 24dp | 32dp |

- Dùng `match_parent`, `wrap_content`, `0dp (match constraint)`; trừ khi bắt buộc, không hard-code chiều rộng.
- 1dp hairline cho divider/border (`pure_card_stroke`, `pure_outline_variant`).
- Không xếp quá 3 tầng `LinearLayout` có `weight`; ưu tiên `ConstraintLayout` hoặc custom `View` đã có.

> **Lỗi đã từng xảy ra:** trong `LinearLayout` **dọc**, `layout_weight` chỉ áp cho **chiều cao**. `LinearLayout.LayoutParams(0, 0, 1f)` làm child **rộng 0dp** → nội dung vô hình. Muốn child lấp đầy width và co giãn height: `LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)`. Xem `PlayerFullscreenPanelView`.

### 2.5 Shape, elevation, border

| Thành phần | Quy chuẩn |
| --- | --- |
| Card video/playlist/channel | Dùng `bg_video_card` / `bg_playlist_card` tương ứng, radius 12–16dp, stroke 1dp, elevation 0dp |
| Hero/empty card | `bg_hero_card`, radius 20dp, stroke `pure_hero_stroke` |
| Mini player | `MaterialCardView`, radius 20dp, stroke 1dp `pure_mini_player_stroke`, elevation 0dp |
| Pill/chip | radius 100dp, **touch target ≥48dp** (thanh chip/row có thể cao 48dp), padding ngang 12–16dp |
| Dialog/sheet | radius 24dp |
| Fullscreen panel | nền `bg_player_sheet`, elevation 12dp, scrim `#96000000` |
| Player HUD control | elevation 0dp, nền gradient/pill có độ trong suốt |

Elevation chỉ dùng để tách lớp **thật sự chồng lên** (panel, popup). Không dùng bóng để tạo "đẹp" trên card phẳng.

### 2.6 Motion

Hai scheme:

- **Standard (mặc định cho tiện ích):** không overshoot. Dùng cho thu nhỏ player, kéo fullscreen, đóng/mở sheet, đổi tab.
- **Expressive (tiết chế):** chỉ cho khoảnh khắc "hero" (mở playlist lớn, chuyển tab lần đầu, success state).

Thông số hiện hành:

| Hành động | Giá trị |
| --- | --- |
| Minimize player | Spring stiffness `350`, damping `1f` (không nảy), commit khi kéo quá `0.4f` |
| Kéo/xoay fullscreen | Spring stiffness `350`, damping `1f` |
| Fullscreen panel vào/ra | `180ms` / `160ms`, translateX từ phải |
| HUD ẩn/hiện | `160ms` / `120ms` |
| Ripple/state change | `100–150ms` |
| Chuyển pane lớn | `300ms`, easing `cubic-bezier(0.2, 0, 0, 1)` |

Không animation >300ms cho thao tác lặp lại. Luôn `animate().cancel()` trước khi chạy animation mới. Tôn trọng cài đặt "Remove animations"/reduced motion của hệ thống: chuyển sang đổi visibility ngay.

### 2.7 Icon & touch target

- Icon nằm trong `res/drawable/`, tên `ic_<nghĩa>.xml` (vd `ic_play_arrow`, `ic_pause`, `ic_subtitles`, `ic_queue_music`, `ic_close`).
- Kích thước glyph 24dp; Padding để touch target **≥48×48dp**. Icon nhỏ (22dp) chỉ được phép nếu parent/row đạt 48dp.
- Tint bằng `pure_on_surface`, `pure_on_surface_variant`, `pure_nav_*` hoặc `pure_player_on_scrim`; không hard-code `white`/`black` trừ scrim video.
- Mỗi icon-button có `contentDescription` bằng tiếng Việt, ví dụ `"Tạm dừng"`, `"Đóng cài đặt"`, `"Mở danh sách phát"`.
- Khoảng cách tối thiểu giữa hai target 8dp.

---

## 3. Shell & điều hướng

### 3.1 Cấu trúc

`PageActivity` là khung chung cho mọi tab. Layout: `res/layout/activity_page.xml`.

```
player_window_root
├── page_root (ngang)
│   ├── page_side_nav  → page_rail (Medium) | page_drawer (Expanded)
│   └── page_main
│       ├── page_content_container  ← Activity cụ thể inject view vào đây
│       ├── page_mini_player
│       └── page_bottom_nav        ← chỉ Compact
└── page_player_overlay            ← PlayerNativeView, đè lên toàn shell
```

- 7 Activity đều `singleTop`, `resizeableActivity=true`, `supportsPictureInPicture=true`, tự xử lý `orientation|screenSize|screenLayout|smallestScreenSize`.
- Chuyển trang qua `PageNavigator` với `FLAG_ACTIVITY_REORDER_TO_FRONT or FLAG_ACTIVITY_SINGLE_TOP` để giữ vị trí cuộn.
- Không tạo Fragment/NavGraph mới; mỗi màn hình là `Activity` + `ViewModel` + custom `View`.

### 3.2 Ánh xạ điều hướng theo lớp

| Lớp | Component | Điểm đến | Ghi chú |
| --- | --- | --- | --- |
| Compact (<600dp) | `view_page_bottom_nav.xml`, cao 68dp | Trang chủ · Đăng ký · Bạn | Tìm kiếm/Cài đặt là action trên thanh công cụ |
| Medium (600–839dp) | `view_page_rail.xml`, rộng 84dp | Trang chủ · Đăng ký · Bạn · Cài đặt | Rail cố định bên trái, không che nội dung |
| Expanded (>=840dp) | `view_page_drawer.xml`, rộng 256dp | Trang chủ · Đăng ký · Bạn · Cài đặt | Drawer cố định, có brand hero + footer phiên bản |

- Selection state: pill nền `pure_nav_selected_bg`, icon `pure_nav_selected`, text đậm. Trạng thái không dùng màu đỏ làm tín hiệu chọn (đỏ là điểm nhấn nội dung).
- Mini player nằm ngay trên bottom nav (Compact) hoặc sát đáy `page_main` (Medium/Expanded), không đè lên nav.
- Snackbar anchor vào `page_main`; trên Expanded tránh đè drawer.

### 3.3 Back &stack

Thứ tự xử lý Back, không được đổi:

1. Nếu player overlay đang mở: đóng lớp trên cùng (`dismissTopmostSheet()`) → thoát fullscreen → thu nhỏ player. `dismissOpenSheets()` chỉ dùng khi dọn toàn bộ (PiP/release/thoát fullscreen).
2. Nếu đang ở Home: `finishAffinity()`.
3. Các tab khác: quay lại `backParentTab` rồi `finish()`.

Khi resize/gập đổi lớp, giữ nguyên `selectedTab` và nội dung đang mở; chỉ đổi component điều hướng.

---

## 4. Hệ thống thích ứng

### 4.1 Breakpoint — nguồn duy nhất

File: `app/src/main/java/com/luxysiv/puretube/ui/adaptive/WindowSize.kt`

| Lớp | Chiều rộng |
| --- | --- |
| Compact | `< 600dp` |
| Medium | `600–839dp` |
| Expanded | `>= 840dp` |

Chiều cao (theo Android, dùng khi xét fullscreen/landscape): Compact `<480dp`, Medium `480–899dp`, Expanded `>=900dp`. Không dùng height class để quyết định số cột feed, chỉ dùng cho player/HUD.

**Quy tắc:** mọi quyết định layout đọc từ `WindowSize`/window metrics hiện tại. Không dùng `isTablet`, không hard-code theo tên thiết bị, không tạo thêm hàm `if (width > X)` rời rạc outside `WindowSize.kt`.

### 4.2 Lưới nội dung

| Bề rộng | Số cột video |
| --- | --- |
| `<600dp` | 1 |
| `600–899dp` | 2 |
| `900–1239dp` | 3 |
| `>=1240dp` | 4 |

Ngoại lệ đã quyết định:
- Library: 2 cột từ `>=720dp`.
- Settings: 2 cột chỉ khi Expanded.

Card trong cùng một lưới phải cùng chiều cao thumbnail; metadata được cố định 2 dòng để tránh ragged grid. Header/section title chiếm toàn bộ span.

### 4.3 Canonical layout cho từng loại màn hình

| Màn hình | Canonical | Compact | Medium | Expanded / Fold mở rộng |
| --- | --- | --- | --- | --- |
| Home / Trending | Feed | 1 cột, chip cuộn ngang | 2 cột | 3–4 cột, chip cố định |
| Search | Feed | 1 cột + filter sheet | 2 cột | 3–4 cột, filter pane bên phải nếu đủ rộng |
| Subscriptions | Feed | 1 cột + chip kênh | 2 cột | 3 cột, chip kênh dạng rail ngang |
| Playlist / Channel / Library | Feed hoặc List-detail | Danh sách đơn | 2 cột | Danh sách trái + chi tiết/phụ phải |
| Settings | Supporting pane | 1 cột | 1 cột rộng | 2 cột: nhóm cài đặt trái, nội dung/chú thích phải |
| Player xem video | Supporting pane | Video + info cuộn dưới | Video trái ~60% / info phải ~40% | Video trái ~60–70% / info phải ~30–40% |

Tỷ lệ supporting pane: Medium `50/50` nếu nội dung phụ ngắn; Expanded `70/30`. Không bao giờ ép video xuống dưới 320dp chiều cao khi còn có thể xếp ngang.

Quyết định implement: Settings dùng supporting pane thật ở Expanded (nhóm trái, nội dung + chú thích phải, `30/70`); Playlist / Channel / Library giữ Feed ở mọi lớp vì canonical cho phép `Feed hoặc List-detail` và các màn này không có payload chi tiết độc lập để tách pane.

### 4.4 Insets & edge-to-edge

- `PageActivity` bật edge-to-edge. Insets được áp tập trung:
  - `pageRoot` left/right, `page_content_container` top.
  - Bottom nav nhận bottom inset; rail/drawer nhận bottom + start inset.
  - Player: HUD/nội dung nhận top/cutout inset; fullscreen/PiP dùng persistent inset; embedded video được đẩy xuống dưới status bar.
- Không `setPadding` cứng cho system bar trong View con. Không dùng `fitsSystemWindows` chồng chéo.
- Khi bàn phím mở (Search), giữ ô tìm và gợi ý visible; cuộn nội dung chứ không co nút gửi.

### 4.5 Xoay & cấu hình

- Cho phép xoay tự do. **Không khoá fullscreen ở ngang**, không ép portrait.
- `PageActivity.onConfigurationChanged()` gọi lại `applyResponsiveLayout()` và `updateLayoutMetrics()`.
- `PlayerNativeView` tính lại geometry sau xoay/resize; không recreate surface, không mất vị trí phát.
- Configuration change không được làm mất: trạng thái cuộn, tab đang chọn, sheet/panel đang mở, vị trí phát.

### 4.6 Foldable — yêu cầu bắt buộc khi sửa UI liên quan

**HIỆN TẠI:** `PageActivity` thu thập `WindowInfoTracker.windowLayoutInfo()` và đẩy `FoldLayoutState` xuống các `FoldAwareView` (trong đó có `PlayerNativeView`). `currentWindowWidthDp()` vẫn là nguồn width class duy nhất; `FoldingFeature` chỉ bổ sung posture/hinge.

**BẮT BUỘC khi implement/sửa phần nhạy fold:**

- Dùng Jetpack WindowManager `WindowInfoTracker` để lấy `FoldingFeature` (`state`, `orientation`, `occlusionType`, `isSeparating`, `bounds`) trong `PageActivity`/custom View, rồi đẩy state xuống View. Không đoán bằng `sw600dp`.
- Khi `isSeparating == true`, coi fold/hinge là ranh giới pane thật:
  - **Book posture** (hinge dọc): danh sách bên trái, chi tiết/video bên phải; cắt tại `bounds`.
  - **Tabletop posture** (hinge ngang, `HALF_OPENED`): video nửa trên, điều khiển/bình luận/danh sách nửa dưới. Đây là điểm khác biệt thật của app trên foldable.
- Không đặt control, text quan trọng, nút đóng hoặc touch target trong vùng `bounds` khi `isSeparating`; giữ tối thiểu 16dp khoảng cách với vùng gập.
- Nếu `occlusionType == FULL` (dual-screen), không render nội dung dưới hinge.
- Trifold: chỉ dùng width class lớn; không giả tabletop (trifold không hỗ trợ `HALF_OPENED`).
- Test bắt buộc trên emulator `Foldable (1:1 inner display)`, `Foldable (4:3 inner display)`, `Resizable (ChromeOS)` và split-screen 50/50.
- Gập/mở không được re-create Activity hay reset player.

---

## 5. Màn hình & thành phần

### 5.1 Home

- Header: brand PureTube + action search/notification thay vì logo YouTube.
- Tab `Thịnh hành` / `Dành cho bạn` giữ vị trí cuộn riêng; indicator dưới tab, không dùng màu đỏ làm nền chọn.
- Chip category: `Tất cả · Âm nhạc · Trò chơi · Tin tức · Học tập`. Chip selected dùng `pure_nav_selected_bg` + `pure_nav_selected`; không chip hard-code/giả lập.
- Feed dùng `HomeAdapter` + `DiffUtil`, infinite bằng continuation thật. Footer: `Đang tải thêm…` → `Thử lại` khi lỗi; không giữ chân item trùng.
- Card: thumbnail 16:9, duration góc phải dưới, avatar 24dp, title 2 dòng (Title Medium), metadata 1 dòng (Body Small), tiến độ xem 3dp bottom.

### 5.2 Search

- Ô tìm bo tròn 100dp, icon search + mic, always visible khi bàn phím mở.
- Gợi ý/lịch sử là danh sách phẳng, mỗi row ≥48dp.
- Filter chips dạng horizontally scrollable; kết quả dùng chung `VideoCardView`/`PlaylistCardView` với Home.
- Không result → empty state có illustration `img_empty_search.jpg`, headline 20sp, sub 14sp, hành động "Xoá bộ lọc".

### 5.3 Subscriptions

- Chip kênh lọc nằm dưới header, cuộn ngang; selected chip như Home.
- Pull-to-refresh có trạng thái rõ ràng; footer continuation như Home.
- Empty state `img_empty_subscriptions.jpg` + CTA mở Cài đặt/Đăng ký; không hiển thị feed giả khi chưa đăng ký kênh.
- Quản lý kênh là sheet; row kênh có avatar, tên, nút huỷ đăng ký 48dp.

### 5.4 Playlist & Channel

- Playlist: header cover 16:9 hoặc gradient, title (Display/Headline), count (Body Small), nút Phát tất cả (primary), danh sách `CompactVideoCardView`.
- Channel: avatar, tên, subscriber, nút Đăng ký, tab Video/Danh sách phát; List-detail trên Expanded.
- Bấm video trong playlist phát trong ngữ cảnh playlist đó (`queue.playlist`), không rơi về mix mặc định.

### 5.5 Library

- Chip bộ sưu tập: Lịch sử / Đã thích / Xem sau.
- Nhóm theo Hôm nay / Hôm qua / ngày cụ thể; sticky header nhẹ (nền `pure_surface`, không bóng).
- Tìm kiếm local ngay trong trang; xoá từng item hoặc xoá toàn bộ cần confirmation.
- 2 cột từ `>=720dp`, ngược lại 1 cột.

### 5.6 Settings

- Nhóm theo card `bg_settings_card`, tiêu đề nhóm Title Small.
- Expanded: 2 cột, nhóm trái + giải thích chi tiết phải; Compact/Medium: 1 cột.
- Cài đặt chung sở hữu pitch (`settings_pitch`) và sleep timer. **Player settings không có pitch/reset**; chỉ có chất lượng, tốc độ, phụ đề, bỏ qua đoạn im lặng.
- Toggle dùng `SwitchCompat` trong row ≥52dp; giá trị hiện tại hiển thị bên phải (Body Medium, `pure_on_surface_variant`).

### 5.7 Trạng thái loading / empty / error

| Trạng thái | Hành vi |
| --- | --- |
| Loading đầu | Skeleton `bg_skeleton`, không spinnerfull màn chặn tương tác |
| Loading thêm | Footer 56dp + "Đang tải thêm…" |
| Lỗi mạng | Inline error + nút "Thử lại" ≥48dp, giữ dữ liệu cũ đã tải |
| Empty | `img_empty_*.jpg`, headline + sub + 1 CTA duy nhất |
| Offline | Giữ cache Room; không thay nội dung bằng thông báo trắng |

---

## 6. Player system

### 6.1 Surface & trạng thái

- `PlayerSurfaceHost` tạo **một** `PlayerView` (`view_player.xml`, TextureView) và re-parent giữa:
  embedded watch page → mini player → fullscreen → PiP.
- Không inflate `PlayerView` thứ hai. Không tiêu huỷ `ExoPlayer` khi đổi trạng thái UI.
- `MinimizeClipLayout` scale/translate toàn trang xem về khung mini player (radius 8dp, spring 350, commit 0.4).

| Trạng thái | Bố cục |
| --- | --- |
| Embedded Compact | Video full chiều ngang, info/comments/related cuộn bên dưới |
| Embedded Medium/Expanded (`width >=600dp`, không fullscreen/PiP) | Video trái 60%, details sheet phải 40%, cuộn độc lập |
| Fullscreen | Video full màn, HUD overlay, xoay tự do |
| PiP | Chỉ surface + điều khiển hệ thống; actions play/pause, prev, next; aspect clamp 0.42–2.39 |

### 6.2 HUD

- Hai chế độ: compact (embedded) và full (fullscreen). Tự ẩn sau inactivity; chạm để hiện.
- Controls hiện được phép: top bar (back, title, channel), center play/pause, tua 10s bằng double-tap trái/phải, double-tap giữa play/pause, seek bar, next, captions, playlist (`hud_mix`), settings (`hud_settings`), fullscreen/PiP, lock.
- **Không có** `hud_queue`, `hud_rewind`, `hud_forward`. Không thêm lại nút trùng double-tap.
- Fullscreen gestures: vuốt dọc trái = sáng, phải = âm lượng, kéo ngang = seek, chạm giữ = lock, pinch = zoom.
- Khi lock, chỉ hiện nút mở khoá; mọi gesture khác bị chặn cho đến khi mở.

### 6.3 Settings & playlist — chính sách sheet/panel

| Ngữ cảnh | Cài đặt | Playlist/queue |
| --- | --- | --- |
| Embedded | `BottomSheetDialog` nội bộ player (`settingsDialog`) | `BottomSheetDialog` (`mixDialog`) |
| Fullscreen | `PlayerFullscreenPanelView` mode `SETTINGS` | `PlayerFullscreenPanelView` mode `PLAYLIST` |
| PiP | Đóng mọi sheet/panel trước khi vào | Đóng mọi sheet/panel trước khi vào |

**Cấm** dùng `createSheet()`/`configureSheet()`/`AnchoredBottomSheetDialog` dùng chung với comments/description cho settings/playlist ở fullscreen. Hai hệ thống này không được trộn state.

Chi tiết `PlayerFullscreenPanelView`:
- Là `View` thường nằm trong `player_activity_root`, scrim `#96000000`, panel phải.
- Width: portrait `min(420dp, 92% width)`, landscape `min(420dp, 45% width)`, `gravity = END`.
- Header có title + close 48dp; nội dung nằm trong `ScrollView` có `layout_width = MATCH_PARENT`, `layout_height = 0`, `layout_weight = 1` (xem §2.4).
- Show/hide: 180/160ms; `dismissOpenSheets()` đóng ngay (`immediate = true`).
- Đổi mode SETTINGS → PLAYLIST phải gọi `playerHud.setSettingsOpen(false)`; `showFullscreenPanel()` luôn set cờ theo mode mới.
- Refresh khi đổi video/quality/speed/caption phải rebuild đúng container đang hiện; không dựng lại sheet nhúng khi panel đang mở.

### 6.4 Back & dismiss precedence

```
Back / dismissOpenSheets()
  1. PlayerFullsheetPanelView đang mở  → hide(immediate) + reset HUD flag
  2. BottomSheetDialog đang mở        → dismiss()
  3. isFullscreen                     → thoát fullscreen
  4. còn lại                          → thu nhỏ player
```

Không được để sheet/panel tồn tại khi thoát fullscreen hoặc vào PiP (`updateLayoutMetrics()` đóng panel nếu `!fullscreen && !inPip`).

---

## 7. Resource & code conventions

| Loại | Quy ước | Ví dụ |
| --- | --- | --- |
| Icon | `ic_<semantic>.xml` | `ic_close`, `ic_subtitles` |
| Background/shape | `bg_<region>_<state>.xml` | `bg_player_sheet`, `bg_nav_pill_selected` |
| Progress/thumb | `progress_*`, `thumb_*` | `progress_player_seek` |
| Empty illustration | `img_empty_<screen>.jpg` | `img_empty_home.jpg` |
| String | prefix theo domain | `nav_*`, `mini_player_*`, `player_*`, `settings_*`, `error_*` |
| Format string | dùng positional arg | `%1$s`, `%1$d` |

- Mọi text hiển thị nằm trong `strings.xml`, tiếng Việt tự nhiên. Không hard-code text trong custom View.
- Custom View nhận state qua hàm `bind(...)`/`update...`, callback qua lambda; không đọc `ViewModel` trực tiếp trong View.
- Khi thêm token màu: thêm cả `values/colors.xml` và `values-night/colors.xml`, map trong `themes.xml`, rồi cập nhật bảng §2.2.

---

## 8. Governance

- `docs/UI_SYSTEM.md` là **duy nhất** tài liệu UI normative. Không tạo `UI_GUIDE_2.md`, `DESIGN_NOTES.md`, v.v.
- Các file sau là lịch sử/khảo sát, **không được dùng làm thiết kế**: `IMPROVEMENT_PLAN.md`, `local-subscriptions.md`, `releases/*`, `INNERTUBE_HOME_SEARCH_SURVEY.md`.
- Đã xoá (không tạo lại): `PLAYER_REDESIGN.md`, `PLAYER_UI_BUG_REPORT.md`, `TUBULAR_RESEARCH.md`.
- Mỗi commit đổi UI phải:
  1. Cập nhật tài liệu này nếu token/breakpoint/chính sách thay đổi.
  2. Giữ test Robolectric liên quan xanh (`PlayerNativeViewSheetTest`, `PlayerNativeViewFullscreenSheetTest`, ...).
  3. Kiểm tra đủ 3 lớp width + 2 posture foldable + DayNight + font scale.

---

## 9. Checklist nghiệm thu (phải đọc từng dòng trước khi báo xong)

- [ ] Không có màu YouTube cố định/hard-code; mọi màu dùng `pure_*` hoặc scrim player.
- [ ] DayNight đúng; `primary ⇄ on_primary`, `surface ⇄ on_surface`; divider dùng `outline_variant`.
- [ ] Chỉ dùng font scale §2.3; không chữ <11sp; test font scale 1.3/2.0 không cắt.
- [ ] Spacing là bội của 4dp; margin 16/24/32 theo lớp; không hard-code width không cần thiết.
- [ ] Child trong `LinearLayout` dọc có `MATCH_PARENT` width nếu cần hiện nội dung.
- [ ] Mọi touch target ≥48×48dp, có `contentDescription`, TalkBack đọc được.
- [ ] Compact/Medium/Expanded đều được kiểm tra; grid đúng 1/2/3/4 cột.
- [ ] Split-screen resize không reset trạng thái; folding feature không bị nội dung quan trọng đè lên.
- [ ] Shell nav đúng component theo lớp; Back đúng thứ tự §3.3.
- [ ] Player dùng đúng một `PlayerView`; embedded/two-column/fullscreen/PiP đúng bảng §6.1.
- [ ] Settings/playlist fullscreen dùng `PlayerFullscreenPanelView`, không dùng sheet HUD; embedded vẫn dùng sheet riêng.
- [ ] Đổi mode panel cập nhật `setSettingsOpen`; thoát fullscreen/PiP đóng panel.
- [ ] HUD không có lại queue/rewind/forward; gesture double-tap không bị chồng nút.
- [ ] Loading/empty/error có CTA rõ, giữ dữ liệu cũ khi retry.
- [ ] Unit test Robolectric liên quan xanh; CI `testDebugUnitTest` + build release xanh.
- [ ] Không tài liệu UI mới được tạo; mọi thay đổi đã ghi vào file này.
