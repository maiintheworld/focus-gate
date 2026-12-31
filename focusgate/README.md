# Cổng Tập Trung (Focus Gate)

Giữ tất cả ứng dụng trên điện thoại Android (Android 10 trở lên), nhưng chỉ ứng dụng
được cho phép mới mở được. Ứng dụng bị chặn vẫn hiện biểu tượng, bấm vào báo "đang tạm dừng".
Chỉ người giữ mã PIN mới đổi được danh sách, tạm mở thêm app, hoặc xem thời gian sử dụng.
Ứng dụng không có quyền Internet, không đọc tin nhắn, không theo dõi vị trí, không gửi dữ liệu đi đâu.

## Dành cho người lớn, có sự đồng ý
Đây là công cụ tự nguyện cho người đã trưởng thành. Người dùng điện thoại cần đọc và đồng ý ở
màn hình đầu. Chỉ dùng khi cả hai cùng thống nhất.

## Chuẩn bị
- Sao lưu ảnh, danh bạ và **tin nhắn Zalo**. Việc cài đặt sẽ xoá sạch điện thoại.
- Chuẩn bị đăng nhập lại Zalo, ngân hàng, Google (mật khẩu, SIM để nhận mã).
- Trên máy tính: cài "SDK Platform-Tools" của Google (có lệnh `adb`) và cáp USB truyền dữ liệu.

## Cài đặt
1. Khôi phục cài đặt gốc. Khi thiết lập, **bỏ qua đăng nhập Google** và tài khoản hãng.
   (Android từ chối bước 4 nếu đã có tài khoản.)
2. Vào Cài đặt > Giới thiệu > bấm **Số bản dựng** 7 lần. Trong Tùy chọn nhà phát triển, bật **Gỡ lỗi USB**.
   Máy Xiaomi: bật thêm **USB debugging (Security settings)** và **Install via USB** nếu có.
3. Cắm cáp, chấp nhận lời nhắc trên điện thoại, rồi chạy:
   `adb install app-debug.apk`
4. Chạy tiếp:
   `adb shell dpm set-device-owner org.family.focusgate/.AdminReceiver`
   (phải hiện `Success`)
5. Cho phép xem thời gian sử dụng (một lần):
   `adb shell appops set org.family.focusgate android:get_usage_stats allow`
   (Hoặc sau này mở app > Thời gian sử dụng > Mở phần cài đặt quyền > bật Cổng Tập Trung.)
6. Đăng nhập Google, cài Zalo và ứng dụng ngân hàng từ Play Store, đăng nhập cả hai.
7. Tắt Tùy chọn nhà phát triển. Mở app ngân hàng kiểm tra chạy được.

## Bật cổng
1. Mở Cổng Tập Trung. Người dùng đọc thỏa thuận, chọn các app **luôn được mở**
   (Zalo, Điện thoại, Tin nhắn, Ngân hàng), và đánh dấu đồng ý.
2. Người kiểm soát đặt mã PIN 6–12 số, rồi bấm **Bật cổng**.

Giờ các app khác bị tạm dừng; chỉ app được chọn mới mở.

## Dùng hằng ngày (đều cần PIN)
- **Tạm mở một ứng dụng**: chọn app đang bị chặn, chọn 10/30/60 phút. Hết giờ tự chặn lại.
- **Sửa danh sách luôn được mở**: thêm/bớt app được phép.
- **Mở mọi ứng dụng 30 phút để cập nhật**: để cập nhật Zalo, ngân hàng (nên làm ~2 tuần/lần).
- **Thời gian sử dụng**: xem hôm nay và 7 ngày qua, app nào dùng bao lâu. Con trai không xem được (cần PIN).
- **Tắt cổng và gỡ ứng dụng**: mở lại mọi thứ và cho phép gỡ app.

## Giới hạn (nên biết)
- Nếu quên PIN: cách duy nhất là khôi phục cài đặt gốc từ chế độ recovery (nút nguồn + âm lượng),
  sẽ **xoá sạch máy**. Hãy cất PIN cẩn thận.
- Cách recovery đó là lối thoát phần cứng không phần mềm nào chặn được. Mọi cách khác
  (gỡ app, xoá dữ liệu, đặt lại từ Cài đặt, chế độ an toàn, gỡ lỗi USB) đều đã bị chặn.
- Không chặn được trò chơi nhỏ chạy bên trong Zalo hay app khác, và không quản được thiết bị khác.
- Khoá màn hình của máy (vân tay/mật khẩu mở máy) do điện thoại quản, không phải app này.

## Tự build
`gradle testDebugUnitTest assembleDebug` khi đã cài Android SDK.
File APK nằm ở `app/build/outputs/apk/debug/app-debug.apk`.

## Khi con muốn mở một app bị chặn
Màn hình "đang tạm dừng" của Android là của hệ điều hành, app này không thêm nút vào đó được.
Thay vào đó, con mở **Cổng Tập Trung → "Xin mở một ứng dụng"** để gửi yêu cầu cho phụ huynh
(cần đã bật phần theo dõi từ xa — xem ../focusgate-remote/SETUP.md). Phụ huynh duyệt trên trang web,
app sẽ tự mở đúng số phút.
