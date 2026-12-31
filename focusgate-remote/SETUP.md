# Cài đặt phần theo dõi & duyệt từ xa (Firebase)

Bạn cần một dự án Firebase (miễn phí ở mức nhỏ) bằng tài khoản Google.

## 1. Tạo dự án
1. Vào https://console.firebase.google.com → Add project.
2. Trong dự án: bật **Authentication** → Sign-in method → bật **Google**.
3. Bật **Firestore Database** → Create database → chọn chế độ Production.

## 2. Nạp luật bảo mật và trang web
Trên máy tính (đã cài Node.js):
```
npm install -g firebase-tools
firebase login
cd focusgate-remote
firebase use --add            # chọn dự án vừa tạo
firebase deploy --only firestore:rules,hosting
```
Sau khi deploy, Firebase cho bạn một địa chỉ web (…web.app). Mở trên Safari iPhone,
bấm Chia sẻ → Thêm vào MH chính để dùng như một app.

## 3. Cấu hình trang web
1. Firebase console → Project settings → Your apps → thêm **Web app**, copy đoạn config.
2. Chép `web/firebase-config.example.js` thành `web/firebase-config.js`, dán config vào,
   rồi deploy lại hosting. Lần đầu bạn đăng nhập Google sẽ tự thành phụ huynh (parent).

## 4. Ghép máy con
1. Trên máy con mở Focus Gate → "Kết nối theo dõi từ xa" → hiện **mã 6 số**.
2. Trên trang web, nhập mã đó để ghép. Xong, bạn thấy trạng thái và yêu cầu của máy con.

## Chi phí & riêng tư
- Mức dùng của một gia đình gần như chắc chắn nằm trong hạn mức miễn phí của Firebase.
- Dữ liệu (trạng thái, yêu cầu, thời gian dùng app) nằm trên cloud Google trong dự án của bạn.
  Không có nội dung tin nhắn, không vị trí. Chỉ phụ huynh đăng nhập mới xem được.

## 5. Thông báo đẩy về iPhone (tùy chọn)
Để nhận thông báo khi con gửi yêu cầu, kể cả khi không mở sẵn trang web:
1. Firebase console → Project settings → **Cloud Messaging** → Web Push certificates →
   tạo "Key pair", copy khóa, dán vào `web/firebase-config.js` ở dòng `FG_VAPID_KEY`.
2. Gửi thông báo cần một **Cloud Function** (thư mục `functions/`). Hàm này cần gói
   **Blaze** của Firebase (có hạn mức miễn phí hằng tháng, gần như không tốn với một gia đình):
   ```
   cd focusgate-remote
   firebase deploy --only functions
   ```
3. Trên iPhone: mở trang web bằng Safari → Chia sẻ → **Thêm vào Màn hình chính**, mở app đó
   ra một lần và bấm **Cho phép** thông báo. (iOS 16.4 trở lên mới có thông báo đẩy cho web.)

Nếu bỏ qua bước này: khi trang web đang mở, bạn vẫn thấy thông báo ngay lúc có yêu cầu mới.

## Cách dùng trang web (hằng ngày)
1. **Mở** app Focus Gate (đã Thêm vào Màn hình chính) → đăng nhập Google (lần đầu).
2. **Trạng thái**: xem cổng đang bật/tắt, cập nhật gần nhất, pin của máy con.
3. **Yêu cầu mở app**: khi con xin mở, thẻ hiện ở đầu → bấm **Duyệt** (app tự mở trên máy con
   đúng số phút) hoặc **Từ chối**.
4. **Điều khiển**: "Mở cả máy 30 phút để cập nhật" khi cần cập nhật Zalo/ngân hàng; "Tắt cổng"
   để mở lại mọi thứ.
5. **Ứng dụng luôn được mở**: tích/bỏ tích rồi **Lưu** để đổi danh sách từ xa.
6. **Thời gian sử dụng**: xem app nào dùng bao lâu (hôm nay / 7 ngày).

Mọi thay đổi đồng bộ với máy con trong vài giây khi máy con có mạng. Khi mất mạng, máy con
vẫn chặn/mở theo cài đặt gần nhất; lệnh mới áp dụng khi có mạng lại.
